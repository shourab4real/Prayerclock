# A pretend eufy service for the virtual tablet
import os;os.makedirs('/tmp/box/k',exist_ok=True)
import json,os,sys,hmac,hashlib,base64,gzip,re
from http.server import *
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.hazmat.primitives import serialization as S
from cryptography.hazmat.primitives.ciphers import Cipher,algorithms as A,modes as M
WANT=sys.argv[1].split(',');LOCAL={'':'2500a7d5617812f9d52515b2c8f20a3d','/v3':'118c12c81e211149304bd70a0c071d01'};KEYS={};st={'cap':'picture' in WANT,'n':0,'stale':'stale' in WANT}
LOG=lambda *a:print(*a,flush=True)
def enc(d,k,z=False):
    d=gzip.compress(d) if z else d;iv=os.urandom(16);n=16-len(d)%16;c=Cipher(A.AES(bytes.fromhex(k)),M.CBC(iv)).encryptor();return base64.b64encode(iv+c.update(d+bytes([n])*n)+c.finalize()).decode()
def dec(b,k):
    b=base64.b64decode(b);c=Cipher(A.AES(bytes.fromhex(k)),M.CBC(b[:16])).decryptor();x=c.update(b[16:])+c.finalize();return x[:-x[-1]]
DEV=[{'device_sn':'T8010N0123456789','device_model':'T8010','device_name':'HomeBase','p2p_did':'EUPRAMA-001234-ABCDE','ip_addr':'10.0.0.9','member':{'member_type':1,'admin_user_id':'0123456789abcdef0123456789abcdef01234567','member_user_id':'AP1'},'params':[{'param_type':1176,'param_value':'192.168.1.142','update_time':9},{'param_type':1103,'param_value':'3','update_time':9}]}]+[{'device_sn':'T8113N%d'%i,'device_model':'T8113','device_name':n,'parent_sn':'T8010N0123456789','device_channel':1,'params':[]} for i,n in enumerate(['Driveway','Front door','Side yard'])]+[{'device_sn':'T8900X','device_model':'T8900','device_name':'Window','station_sn':'T8010N0123456789','device_channel':9}]
class H(BaseHTTPRequestHandler):
    def log_message(s,*a):pass
    def out(s,code,o):
        b=json.dumps(o).encode();s.send_response(code);s.send_header('Content-Length',str(len(b)));s.end_headers();s.wfile.write(b)
    def do_POST(s):
        b=s.rfile.read(int(s.headers['Content-Length'])).decode();host,path=re.match(r'/([^/]+)(/.*)',s.path).groups();h=s.headers;st['n']+=1
        if path=='/passport/estimate_domain':return s.out(200,{'code':0,'data':{'domain':'mega-us-pr.eufy.com','product_domains':{'eufy_security':'security-app.eufylife.com'}}})
        msg=lambda x:(h['x-request-ts']+'+'+h['x-request-once']+'+'+x).encode()
        if path.endswith('/openapi/oauth/key/exchange'):
            v='/v3' if path.startswith('/v3') else '';assert (host=='security-app.eufylife.com')==(v=='/v3');lk=LOCAL[v];j=json.loads(b)['client_public_key']
            assert hmac.new(lk.encode(),msg(j),hashlib.sha256).hexdigest()==h['x-signature'],'sig'
            k=ec.generate_private_key(ec.SECP256R1());sh=k.exchange(ec.ECDH(),ec.EllipticCurvePublicKey.from_encoded_point(ec.SECP256R1(),bytes.fromhex(dec(j,lk).decode())))
            KEYS[h['x-key-ident']]=(sh.hex()[:32],h.get('x-auth-token'));LOG('exchange',v,'as',h.get('x-auth-token'))
            return s.out(200,{'code':0,'data':{'server_public_key':enc(k.public_key().public_bytes(S.Encoding.X962,S.PublicFormat.UncompressedPoint).hex().encode(),lk)}})
        if h['x-key-ident'] not in KEYS:return s.out(463,{'code':4404,'msg':'get identity error'})
        if 'eufylife' in host and h['content-type']!='text/plain':return s.out(403,{'code':4416})
        k,who=KEYS[h['x-key-ident']];assert hmac.new(k.encode(),msg(b),hashlib.sha256).hexdigest()==h['x-signature'],'sig2'
        j=json.loads(dec(b,k));ok=lambda d,z=False:s.out(200,{'code':0,'data':enc(json.dumps(d).encode(),k,z)})
        if path!='/passport/login':LOG(host+path,j)
        if path=='/passport/validate_email':return ok({'enc_text':'sha2'})
        if path=='/passport/generate/captcha':return ok({'captcha_id':'C1','item':'data:image/png;base64,AAAA'})
        if path=='/passport/login':
            SV=ST;x=SV.exchange(ec.ECDH(),ec.EllipticCurvePublicKey.from_encoded_point(ec.SECP256R1(),bytes.fromhex(j['client_secret_info']['public_key'])))
            c=Cipher(A.AES(x),M.CBC(x[:16])).decryptor();p=c.update(base64.b64decode(j['password']))+c.finalize();p=p[:-p[-1]].decode()
            LOG('login',{a:b for a,b in j.items() if a not in('password','client_secret_info')},'token',h.get('x-auth-token'))
            if p!=hashlib.sha256(b'secret1').hexdigest():return s.out(200,{'code':26006,'msg':'wrong password'})
            if st['cap'] and j.get('answer')!='AB12' and not j['verify_code']:return s.out(200,{'code':100033 if j.get('answer') else 100032,'msg':'captcha'})
            d={'ap_cloud_user_id':'AP1','user_id':'U1','auth_token':'TOK2' if j['verify_code'] else 'TOK1','fa_info':{'info':''}}
            if 'code' in WANT and not j['verify_code']:d['fa_info']={'info':'x'}
            if j['verify_code'] and (j['verify_code']!='123456' or h.get('x-auth-token')!='TOK1'):return s.out(200,{'code':26050,'msg':'verify code error'})
            return ok(d)
        if path=='/app/sendmsg/verify_code':assert h['x-auth-token']=='TOK1';return ok({})
        assert h['gtoken']==hashlib.md5(b'U1').hexdigest()
        if 'dead' in WANT and 'cipher' in path:return s.out(401,{'code':26084,'msg':'token = TOKSECRET99 kicked out'})
        if st['stale']:st['stale']=False;KEYS.clear();return s.out(463,{'code':4404,'msg':'get identity error'})
        if path.endswith('get_house_list'):return ok({'house_infos':[{'house_id':'H1'}]})
        if path.endswith('get_devs_list'):return ok({'devices':DEV if j.get('house_id') else DEV[:1]},True)
        if path.endswith('get_ciphers'):return ok([{'cipher_id':j['cipher_ids'][0],'private_key':open('/tmp/box/k/rsa').read(),'ecc_private_key':'ECCKEY'}])
        LOG('??',path);s.out(404,{'code':1})
ST=ec.generate_private_key(ec.SECP256R1());open('/tmp/box/k/static','w').write(ST.public_key().public_bytes(S.Encoding.X962,S.PublicFormat.UncompressedPoint).hex())
ThreadingHTTPServer(('0.0.0.0',8777),H).serve_forever()
