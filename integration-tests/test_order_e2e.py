#!/usr/bin/env python3
"""End-to-end tests against the running local Darkstore Docker Compose stack."""
import json
import os
import subprocess
import time
import unittest
from decimal import Decimal
from urllib.error import HTTPError
from urllib.request import Request, urlopen
from uuid import UUID, uuid4

BASE = os.getenv('E2E_BASE_URL', 'http://localhost:8080').rstrip('/')
PRODUCT = 'cccccccc-1111-1111-1111-111111111111'
SECOND = 'eeeeeeee-1111-1111-1111-111111111111'
PHONE = os.getenv('E2E_PHONE', '+70000000001')
PASSWORD = os.getenv('E2E_PASSWORD', 'admin123')


def request(method, path, data=None, token=None):
    headers = {'Accept': 'application/json'}
    if data is not None:
        headers['Content-Type'] = 'application/json'
    if token:
        headers['Authorization'] = 'Bearer ' + token
    req = Request(BASE + '/api/v1' + path, method=method, headers=headers,
                  data=None if data is None else json.dumps(data).encode())
    try:
        with urlopen(req, timeout=40) as response:
            status, body = response.status, response.read()
    except HTTPError as exc:
        status, body = exc.code, exc.read()
    try:
        return status, json.loads(body, parse_float=Decimal) if body else None
    except ValueError:
        return status, body.decode(errors='replace')


def compose(*args, **kwargs):
    return subprocess.run(['docker', 'compose', *args], check=True, timeout=240, **kwargs)


def sql(db, query):
    return compose('exec', '-T', 'postgres', 'sh', '-c',
                   'exec psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$1" -At -c "$2"',
                   'sh', db, query, capture_output=True, text=True).stdout.strip()


def stock(product):
    result = sql('inventory_db', f"SELECT quantity,reserved_quantity FROM stock WHERE product_id='{UUID(product)}'")
    return tuple(map(int, result.split('|')))


def payload(name, items):
    return {'customerName': name, 'customerPhone': PHONE, 'paymentType': 'CARD',
            'address': {'city': 'Novosibirsk', 'street': 'Test', 'house': '1'},
            'items': [{'productId': p, 'quantity': q} for p, q in items]}


class OrderE2E(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        status, body = request('POST', '/auth/login', {'phone': PHONE, 'password': PASSWORD})
        if status != 200:
            raise AssertionError(f'Login failed: HTTP {status}')
        cls.token, cls.user_id = body['accessToken'], body['userId']
        status, body = request('GET', '/products/' + PRODUCT)
        if status != 200:
            raise AssertionError(f'Demo product not available: HTTP {status}')
        cls.price = Decimal(str(body['price']))

    def call(self, method, path, expected, data=None):
        status, body = request(method, path, data, self.token)
        self.assertIn(status, expected if isinstance(expected, tuple) else (expected,), f'{path}: {body}')
        return body

    def create(self, name, items):
        order = self.call('POST', '/orders', 202, payload(name, items))
        self.assertEqual('PENDING', order['status'])
        self.assertEqual(self.user_id, order['userId'])
        return str(UUID(order['id']))

    def wait_status(self, order_id, expected):
        deadline = time.monotonic() + 90
        while True:
            order = self.call('GET', '/orders/' + order_id, 200)
            if order['status'] == expected:
                return order
            if time.monotonic() >= deadline:
                self.fail(f'{order_id}: expected {expected}, got {order["status"]}')
            time.sleep(1)

    def reservation(self, order_id):
        return sql('inventory_db', f"SELECT status FROM stock_reservation WHERE order_id='{UUID(order_id)}'")

    def test_01_successful_lifecycle(self):
        before = stock(PRODUCT)
        self.assertGreaterEqual(before[0] - before[1], 2, 'Need at least two available demo units')
        order_id = self.create('E2E-' + uuid4().hex, [(PRODUCT, 2)])
        order = self.wait_status(order_id, 'CREATED')
        self.assertEqual(self.price * 2, order['totalPrice'])
        self.assertEqual('RESERVED', self.reservation(order_id))
        self.assertEqual((before[0], before[1] + 2), stock(PRODUCT))
        self.call('PATCH', f'/orders/{order_id}/status?status=ASSEMBLED', 202)
        self.wait_status(order_id, 'ASSEMBLED')
        self.assertEqual('CONSUMED', self.reservation(order_id))
        self.assertEqual((before[0] - 2, before[1]), stock(PRODUCT))
        for status in ('SHIPPED', 'DELIVERED', 'COMPLETED'):
            order = self.call('PATCH', f'/orders/{order_id}/status?status={status}', 200)
            self.assertEqual(status, order['status'])

    def test_02_insufficient_stock_is_atomic(self):
        before = stock(PRODUCT)
        second = stock(SECOND)
        self.assertGreaterEqual(before[0] - before[1], 1)
        order_id = self.create('E2E-' + uuid4().hex, [(PRODUCT, 1), (SECOND, second[0] - second[1] + 1)])
        self.wait_status(order_id, 'REJECTED')
        self.assertEqual('REJECTED', self.reservation(order_id))
        self.assertEqual(before, stock(PRODUCT))
        self.assertEqual(second, stock(SECOND))

    def test_03_inventory_unavailable(self):
        name = 'E2E-' + uuid4().hex
        try:
            compose('stop', 'inventory-service')
            self.call('POST', '/orders', (503, 504), payload(name, [(PRODUCT, 1)]))
            self.assertEqual('0', sql('order_db', f"SELECT count(*) FROM orders WHERE customer_name='{name}'"))
        finally:
            compose('up', '-d', '--wait', 'inventory-service')


if __name__ == '__main__':
    unittest.main(verbosity=2)
