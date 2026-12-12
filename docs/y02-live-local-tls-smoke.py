#!/usr/bin/env python3
"""Exercise the live Kotlin client test over a local, temporary TLS server."""
import http.server
import importlib.util
import json
import os
import pathlib
import ssl
import subprocess
import tempfile
import threading
import uuid

root = pathlib.Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location('y02_live_session_test', root / 'docs/y02-live-session-test.py')
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)
user_a, user_b, workspace_a, workspace_b = (str(uuid.uuid4()) for _ in range(4))
op_a, op_b, op_c = (str(uuid.uuid4()) for _ in range(3))
token_a, token_b, key = 'fixture-token-a', 'fixture-token-b', 'fixture-public-key'


def event(revision, workspace, operation, index, count, entity_id, action, data):
    return {'revision': revision, 'workspace_id': workspace, 'operation_id': operation,
            'event_index': index, 'event_count': count, 'entity_type': 'card',
            'entity_id': entity_id, 'action': action, 'data': data}


rows = {
    token_a: [event(1, workspace_a, op_a, 0, 2, 'test-a-first', 'upsert', {'title': 'A1'}),
              event(2, workspace_a, op_a, 1, 2, 'test-a-second', 'upsert', {'title': 'A2'}),
              event(3, workspace_a, op_b, 0, 1, 'test-a-deleted', 'delete', None)],
    token_b: [event(1, workspace_b, op_c, 0, 1, 'test-b-only', 'upsert', {'title': 'B'})],
}


class Handler(http.server.BaseHTTPRequestHandler):
    def do_POST(self):
        token = self.headers.get('Authorization', '').removeprefix('Bearer ')
        if self.path != '/rest/v1/rpc/y02_read_changes' or self.headers.get('apikey') != key or token not in rows:
            self.send_error(403)
            return
        request = json.loads(self.rfile.read(int(self.headers['Content-Length'])))
        errors = {5: (410, 'PT410', 'revision_cursor_expired'),
                  6: (409, 'PT409', 'revision_cursor_ahead'),
                  7: (409, 'PT409', 'revision_gap')}
        failure = errors.get(request['p_after']) if token == token_a else None
        if failure:
            status, code, message = failure
            result = {'code': code, 'message': message}
        else:
            status = 200
            result = [row for row in rows[token] if row['revision'] > request['p_after']][:request['p_limit']]
        payload = json.dumps(result).encode()
        self.send_response(status)
        self.send_header('Content-Type', 'application/json')
        self.send_header('Content-Length', str(len(payload)))
        self.end_headers()
        self.wfile.write(payload)

    def log_message(self, *_):
        pass


with tempfile.TemporaryDirectory(prefix='assister-y02-tls-') as name:
    temp = pathlib.Path(name)
    config = temp / 'openssl.cnf'
    config.write_text('[req]\ndistinguished_name=dn\nx509_extensions=ext\nprompt=no\n[dn]\nCN=localhost\n[ext]\nsubjectAltName=DNS:localhost\n')
    cert, private_key, trust = temp / 'cert.pem', temp / 'key.pem', temp / 'trust.p12'
    subprocess.run(['openssl', 'req', '-x509', '-newkey', 'rsa:2048', '-nodes', '-days', '1',
                    '-keyout', str(private_key), '-out', str(cert), '-config', str(config)],
                   stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, check=True)
    java_home = subprocess.check_output(['/usr/libexec/java_home', '-v', '21'], text=True).strip()
    subprocess.run([java_home + '/bin/keytool', '-importcert', '-noprompt', '-alias', 'fixture', '-file', str(cert),
                    '-keystore', str(trust), '-storetype', 'PKCS12', '-storepass', 'fixture-password'],
                   stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, check=True)
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    context.load_cert_chain(str(cert), str(private_key))
    server = http.server.ThreadingHTTPServer(('127.0.0.1', 0), Handler)
    server.socket = context.wrap_socket(server.socket, server_side=True)
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    previous = os.environ.get('JAVA_TOOL_OPTIONS')
    os.environ['JAVA_TOOL_OPTIONS'] = f'-Djavax.net.ssl.trustStore={trust} -Djavax.net.ssl.trustStorePassword=fixture-password'
    try:
        module.run_client(user_a, token_a, user_b, token_b, workspace_a, workspace_b,
                          base=f'https://localhost:{server.server_port}', key=key, fake_cursor_errors=True)
        print('Y02_LIVE_LOCAL_TLS_OK')
    finally:
        if previous is None:
            os.environ.pop('JAVA_TOOL_OPTIONS', None)
        else:
            os.environ['JAVA_TOOL_OPTIONS'] = previous
        server.shutdown()
        server.server_close()
        thread.join(timeout=10)
