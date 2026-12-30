"""Pretend Dodge and Chevrolet services for the tests. python3 tools/cars.py PORT
It keeps what each car was told, and checks the sign-ins, the signed requests and the keys like the real ones."""
import base64, hashlib, hmac, json, sys, time, urllib.parse as U
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
UID = '0123456789abcdef0123456789abcdef'; DV = '2C3CDXCT1RH123456'; GV = '1G1YA2D4XR5123456'; BASE = 'x'
SECRET = 'wJalrXUtnFEMI/K7MDENG+bPxRfiCYEXAMPLEKEY'
S = {'mode': '', 'dodge': [], 'gm': [], 'jobs': {}, 'pins': 0, 'logins': 0, 'v1': False, 'n': 0, 'lock': 'LOCKED', 'eng': 'OFF', 'refresh': 0, 'verifier': '', 'services': ['RDL', 'RDU', 'REON', 'REOFF']}
def b64(o): return base64.urlsafe_b64encode(json.dumps(o).encode()).decode().rstrip('=')
class H(BaseHTTPRequestHandler):
    protocol_version = 'HTTP/1.1'
    def log_message(self, *a): pass
    def send(self, o, code=200, head=()):
        b = o if isinstance(o, bytes) else json.dumps(o).encode(); self.send_response(code)
        for k, v in head: self.send_header(k, v)
        self.send_header('Content-Type', 'text/html' if isinstance(o, bytes) else 'application/json'); self.send_header('Content-Length', str(len(b))); self.end_headers(); self.wfile.write(b)
    def signed(self, body):
        a = self.headers.get('Authorization', ''); u = U.urlsplit(self.path); d = self.headers.get('X-Amz-Date', '')
        if not d: return False
        names = a.split('SignedHeaders=')[1].split(',')[0]; sc = a.split('Credential=')[1].split(',')[0].split('/', 1)[1]
        c = '\n'.join([self.command, u.path, '&'.join(sorted(u.query.split('&'))) if u.query else '', ''.join('%s:%s\n' % (n, self.headers[n]) for n in names.split(';')), names, hashlib.sha256(body).hexdigest()])
        k = ('AWS4' + SECRET).encode()
        for x in sc.split('/'): k = hmac.new(k, x.encode(), hashlib.sha256).digest()
        return hmac.new(k, '\n'.join(['AWS4-HMAC-SHA256', d, sc, hashlib.sha256(c.encode()).hexdigest()]).encode(), hashlib.sha256).hexdigest() == a.split('Signature=')[1]
    def job(self, who, cmd):
        S['n'] += 1; i = 'job-%d' % S['n']; S['jobs'][i] = [time.time(), who, cmd]; S[who].append(cmd); print(who, cmd, flush=True); return i
    def result(self, i):
        t, who, cmd = S['jobs'][i]
        if S['mode'] == 'silent' or time.time() - t < 1.2: return 'pending'
        if S['mode'] == 'refuse': return 'FAILURE'
        if cmd in ('RDL', 'RDU'): S['lock'] = 'LOCKED' if cmd == 'RDL' else 'UNLOCKED'
        if cmd in ('REON', 'REOFF'): S['eng'] = 'ON' if cmd == 'REON' else 'OFF'
        return 'SUCCESS'
    def do_GET(self): self.go(b'')
    def do_POST(self): self.go(self.rfile.read(int(self.headers.get('Content-Length', 0))))
    def go(self, body):
        u = U.urlsplit(self.path); p = u.path; q = dict(U.parse_qsl(u.query, True)); f = dict(U.parse_qsl(body.decode())) if b'=' in body[:40] else {}; me = 'http://' + self.headers['Host']
        if p == '/set': S.update({k: v.split(',') if k == 'services' else v for k, v in q.items()}); return self.send({'ok': 1})
        if p == '/seen': return self.send({k: v for k, v in S.items() if k != 'jobs'})
        # Dodge
        if p == '/accounts.webSdkBootstrap': return self.send({'statusCode': 200, 'errorCode': 0}, head=[('Set-Cookie', 'gmid=abc; path=/')])
        if p == '/accounts.login':
            S['logins'] += 1
            if 'gmid=abc' not in self.headers.get('Cookie', ''): return self.send({'statusCode': 400, 'errorCode': 1, 'errorMessage': 'no cookie'})
            if f.get('password') != 'good&pass=1': return self.send({'statusCode': 403, 'errorCode': 403042, 'errorMessage': 'Invalid LoginID', 'errorDetails': 'invalid loginID or password'})
            return self.send({'statusCode': 200, 'errorCode': 0, 'UID': UID, 'sessionInfo': {'login_token': 'LT'}})
        if p == '/accounts.getJWT': return self.send({'statusCode': 200, 'errorCode': 0, 'id_token': 'JWT'} if f.get('login_token') == 'LT' else {'statusCode': 403, 'errorCode': 1})
        if p == '/v2/cognito/identity/token': return self.send({'IdentityId': 'us-east-1:x', 'Token': 'TK'})
        if p == '/' and 'X-Amz-Target' in self.headers: return self.send({'Credentials': {'AccessKeyId': 'AKID', 'SecretKey': SECRET, 'SessionToken': 'ST+/=', 'Expiration': time.time() + 3600}})
        if '/accounts/' + UID in p:
            if not self.signed(body): print('BAD SIGNATURE', p, flush=True); return self.send({'message': 'The request signature does not match'}, 403)
            if p == '/v4/accounts/%s/vehicles/' % UID: return self.send({'vehicles': [{'vin': DV, 'make': 'DODGE', 'modelDescription': 'Charger Scat Pack', 'year': 2026, 'sdp': 'IGNITE', 'services': [{'service': x, 'serviceEnabled': True} for x in S['services']]}]})
            if p.endswith('/IGNITE/pin/authenticate/'):
                S['pins'] += 1
                return self.send({'token': 'PINTOK', 'expiry': 300000}) if base64.b64decode(json.loads(body)['pin']) == b'4321' else self.send({'message': 'Invalid PIN'}, 403)
            if p.endswith('/%s/remote/' % DV):
                j = json.loads(body)
                if j['pinAuth'] != 'PINTOK': return self.send({'message': 'pin'}, 403)
                if S['mode'] == 'cut': self.job('dodge', j['command']); self.connection.close(); return
                return self.send({'command': j['command'], 'correlationId': self.job('dodge', j['command']), 'responseStatus': 'pending'})
            if p.endswith('/remote/status/'): return self.send({'timestamp': int(time.time() * 1000), 'doors': {'driver': {'status': S['lock']}, 'passenger': {'status': S['lock']}, 'leftRear': {'status': 'NA'}}, 'engine': {'status': S['eng']}})
            if p.endswith('/last-status/'): return self.send({}, 404)
            if '/remote/job-' in p: return self.send({'responseStatus': self.result(p.split('/')[-3])})
            if p.endswith('/notifications/'): return self.send({'notifications': {'items': []}})
        # Chevrolet
        if p.endswith('/oauth2/v2.0/authorize'):
            S['verifier'] = q['code_challenge']
            return self.send(('<h1>Pretend Chevrolet</h1><form action="/signed"><input name=user><input name=state type=hidden value="%s"><button id=go>Sign in</button></form>' % q['state']).encode())
        if p == '/signed': return self.send(b'', 302, [('Location', 'msauth.com.gm.myChevrolet://auth?state=%s&code=CODE' % U.quote(q['state']))])
        if p.endswith('/oauth2/v2.0/token'):
            if S['mode'] == 'gone': return self.send({'error': 'invalid_grant'}, 400)
            if S['mode'] == 'blocked': return self.send(b'<h1>Access Denied</h1>', 403)
            if f['grant_type'] == 'refresh_token': S['refresh'] += 1
            elif f['code'] != 'CODE' or f['redirect_uri'] != 'msauth.com.gm.myChevrolet://auth' or base64.urlsafe_b64encode(hashlib.sha256(f['code_verifier'].encode()).digest()).decode().rstrip('=') != S['verifier']: return self.send({'error': 'invalid_grant'}, 400)
            return self.send({'access_token': 'MS', 'refresh_token': 'RT%d' % S['refresh'], 'expires_in': 3600})
        if p == '/sec/authz/v3/oauth/token': return self.send({'access_token': 'h.' + b64({'vehs': [{'vin': '1GNSKCKD1PR000001'}, {'vin': GV}]}) + '.s', 'expires_in': 1800} if f.get('subject_token') == 'MS' and f.get('device_id') else {}, 200)
        if p.startswith('/veh/cmd/') or p.startswith('/api/v1/account/'):
            if not self.headers.get('Authorization', '').startswith('Bearer h.'): return self.send({}, 401)
            if '/job-' in p: r = self.result(p.split('/')[-1]); return self.send({'requestId': '1', 'requestTime': 'x', 'status': 'IN_PROGRESS' if r == 'pending' else r, 'url': me + p, 'error': {'code': 'X', 'description': 'Vehicle hood is open'} if r == 'FAILURE' else None})
            if S['mode'] == 'plan': return self.send({}, 403)
            if S['v1'] and p.startswith('/veh/cmd/v3'): return self.send({'message': 'Bad Request'}, 400)
            i = self.job('gm', p.split('/')[-2] if p.startswith('/veh') else p.split('/')[-1]); r = {'requestId': '1', 'requestTime': 'x', 'status': 'IN_PROGRESS', 'url': {'rel': '/veh/cmd/requests/' + i, 'none': None, 'evil': 'https://evil.example/x', 'gone404': me + '/nothing'}.get(S['mode'], me + '/veh/cmd/requests/' + i)}
            if S['mode'] == 'empty': return self.send(b'', 200)
            return self.send(r if p.startswith('/veh') else {'commandResponse': dict(r, status='inProgress')})
        print('?', self.command, self.path[:120], flush=True); self.send({}, 404)
if __name__ == '__main__': ThreadingHTTPServer(('0.0.0.0', int(sys.argv[1])), H).serve_forever()
