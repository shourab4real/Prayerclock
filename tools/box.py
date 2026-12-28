# A pretend HomeBase, written from the published format. python3 fake.py KIND LOSS
import socket,struct,sys,time,random,json,re,threading,hashlib,os
from cryptography.hazmat.primitives.asymmetric import ec,rsa,padding
from cryptography.hazmat.primitives import hashes,hmac,serialization as S
from cryptography.hazmat.primitives.ciphers import Cipher,algorithms as A,modes as M
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
KIND,LOSS=sys.argv[1],float(sys.argv[2]);random.seed(5)
SN={'ecc':'T8030P0123456789'}.get(KIND,'T8010N0123456789');DID='EUPRAMA-001234-ABCDE';USER='0123456789abcdef0123456789abcdef01234567';CH=1
did=lambda s:s.split('-')[0].encode().ljust(8,b'\0')+struct.pack('>I',int(s.split('-')[1]))+s.split('-')[2].encode().ljust(8,b'\0')
KEY1=(SN[-7:]+DID[7:16]).encode()
log=lambda *a:print(*a,flush=True)
def ecb(k,d,enc):
    c=Cipher(A.AES(k),M.ECB());x=c.encryptor() if enc else c.decryptor();return x.update(d)+x.finalize()
pad=lambda d:d.ljust(max(16,-(-len(d)//16)*16),b'\0')
def mac(k,*d):
    h=hmac.HMAC(k,hashes.SHA256());[h.update(x) for x in d];return h.finalize()
def kdf(s):
    o=b'';t=b'ECIES'
    while len(o)<48:t=mac(s,t);o+=mac(s,t+b'ECIES')
    return o[:48]
def wrap(data,pub):
    e=ec.generate_private_key(ec.SECP256R1());k=kdf(e.exchange(ec.ECDH(),pub));iv=os.urandom(16)
    n=16-len(data)%16;c=Cipher(A.AES(k[:16]),M.CBC(iv)).encryptor();ct=c.update(data+bytes([n])*n)+c.finalize()
    return e.public_key().public_bytes(S.Encoding.X962,S.PublicFormat.CompressedPoint)+iv+ct+mac(k[16:],iv,ct)
os.makedirs('/tmp/box/k',exist_ok=True)
L2=os.urandom(32) if KIND=='ecc' else b'0123456789ABCDEF'
if KIND=='ecc':
    own=ec.generate_private_key(ec.SECP256R1());open('/tmp/box/k/ecc','w').write('%064x'%own.private_numbers().private_value)
    GW=struct.pack('<i',77)+wrap(L2,own.public_key())+b'\0'*3
elif KIND in('rsa','wrongkey'):
    own=rsa.generate_private_key(65537,1024);k=own if KIND=='rsa' else rsa.generate_private_key(65537,1024)
    import base64;open('/tmp/box/k/rsa','w').write('-----BEGIN RSA PRIVATE KEY-----\n'+base64.b64encode(k.private_bytes(S.Encoding.DER,S.PrivateFormat.PKCS8,S.NoEncryption())).decode()+'\n-----END RSA PRIVATE KEY-----')
    GW=struct.pack('<i',55)+own.public_key().encrypt(L2,padding.PKCS1v15())
else:GW=struct.pack('<i',0)
s=socket.socket(socket.AF_INET,socket.SOCK_DGRAM);s.setsockopt(socket.SOL_SOCKET,socket.SO_REUSEADDR,1);s.bind(('0.0.0.0',32108));s.setsockopt(socket.SOL_SOCKET,socket.SO_SNDBUF,4<<20)
lock=threading.Lock();peer=None;seq={0:0,1:65300,2:0};wait={};seen=set();stop=threading.Event();going=False
def pkt(t,b=b''):return struct.pack('>HH',t,len(b))+b
def tx(kind,frame):
    for i in range(0,len(frame),1024):
        with lock:
            n=seq[kind];seq[kind]=(n+1)&65535;m=pkt(0xf1d0,bytes([0xd1,kind])+struct.pack('>H',n)+frame[i:i+1024]);wait[(kind,n)]=[time.time(),m]
        r=random.random()
        if r<LOSS:continue
        if r<2*LOSS:threading.Timer(.02,lambda m=m:s.sendto(m,peer)).start()
        else:s.sendto(m,peer)
        if i%16384==0:time.sleep(.0005)
def head(cmd,body,ver,ch,sign):return b'XZYH'+struct.pack('<HI',cmd,len(body))+bytes([ver,0,ch,sign,0,0])+body
def again():
    while 1:
        time.sleep(.05)
        for k,v in list(wait.items()):
            if time.time()-v[0]>.25:v[0]=time.time();s.sendto(v[1],peer)
threading.Thread(target=again,daemon=True).start()
def video(key):
    N=[x for x in re.split(b'\0\0\0?\1',open('/tmp/box/full.264','rb').read()) if x];units=[];cur=[]
    for n in N:
        cur.append(n)
        if n[0]&31 in(1,5):units.append(cur);cur=[]
    out=open('/tmp/box/sent','w');mk=os.urandom(32);rk=b'fedcba9876543210';t=int(time.time()*1000);no=0;a=0
    pub=ec.EllipticCurvePublicKey.from_encoded_point(ec.SECP256R1(),b'\4'+bytes.fromhex(key)) if len(key)==128 else rsa.RSAPublicNumbers(65537,int(key,16)).public_key()
    def one(body,isk,t):
        h=lambda n:struct.pack('<IBBHHHHQ',n,1 if isk else 0,0,no&65535,15,1280,720,t)
        if len(key)==128:
            iv=os.urandom(12);x=AESGCM(mk).encrypt(iv,body,b'eufy security');tag,ct=x[-16:],x[:-16]
            return h(len(body))+(wrap(mk,pub) if isk else b'\0'*129)+tag+iv+ct,1
        if isk and len(body)>=128 and KIND!='none':return h(len(body))+pub.encrypt(rk,padding.PKCS1v15())+b'\0'+ecb(rk,body[:128],True)+body[128:],1
        return h(len(body))+body,0
    while not stop.is_set() and a<int(os.environ.get("MANY","4000")):
        u=units[a%len(units)];a+=1;no+=1;t+=66;isk=u[-1][0]&31==5;body=b''.join(b'\0\0\0\1'+n for n in u)
        if isk and a>1:body=b'\0\0\0\1'+units[0][0]+b'\0\0\0\1'+units[0][1]+b'\0\0\0\1'+u[-1]
        if isk:body+=b'\0\0\0\1'+bytes([6])+b'\x55'*2000
        out.write(hashlib.md5(u[-1]).hexdigest()+'\n');out.flush()
        for i in range(0,len(body),64000):
            f,sg=one(body[i:i+64000],isk,t);tx(1,head(1300,f,1,CH,sg))
        tx(1,head(1301,b'\0'*60,1,CH,0));
        if 0:tx(1,head(1300,one(b'\0\0\0\1\x41other',False,t)[0],1,CH+1,0))
        time.sleep(1/30)
while 1:
    m,a=s.recvfrom(65536);t=struct.unpack('>H',m[:2])[0]
    if t==0xf130:s.sendto(pkt(0xf141,did(DID)+b'\0'*4),a);s.sendto(pkt(0xf141,did('OTHERXX-000001-ZZZZZ')+b'\0'*4),a)
    elif t==0xf141:assert m[4:24]==did(DID);peer=a;s.sendto(pkt(0xf142,did(DID)+b'\0'*4),a)
    elif t==0xf1e0:s.sendto(pkt(0xf1e1),a)
    elif t==0xf1d1:
        k=m[5]
        for i in range(struct.unpack('>H',m[6:8])[0]):wait.pop((k,struct.unpack('>H',m[8+2*i:10+2*i])[0]),None)
    elif t==0xf1f0:log('END',time.time());os._exit(0)
    elif t==0xf1d0:
        n=struct.unpack('>H',m[6:8])[0];s.sendto(pkt(0xf1d1,m[4:6]+b'\0\1'+m[6:8]),a)
        if n in seen:continue
        seen.add(n);assert m[8:12]==b'XZYH';cmd=struct.unpack('<H',m[12:14])[0];ln=struct.unpack('<I',m[14:18])[0];ver,cnt,ch,sg,st=m[18:23];b=m[24:24+ln];assert len(b)==ln
        if sg:
            if ver==8:x=AESGCM(L2).decrypt(b[16:28],b[32:]+b[:16],b'eufy security');b=x
            else:b=ecb(L2 if sg==2 else KEY1,b,False)
        if cmd==1100:
            if KIND!='silent':tx(2,head(1100,ecb(KEY1,pad(GW),True) if KIND!='ecc' else GW,8 if KIND=='ecc' else 1,255,1 if KIND!='ecc' else 0))
        elif cmd==1350:
            j=json.loads(b.split(b'\0')[0]);log('1350',{k:(v if k!='payload' else {**v,'key':len(v.get('key',''))}) for k,v in j.items()},'sign',sg,'ver',ver,'ch',ch,'stream',st)
            tx(0,head(1350,struct.pack('<i',0),1,ch,0))
            if j['cmd']==1003 and not going:going=True;threading.Thread(target=video,args=(j['payload']['key'],),daemon=True).start()
            elif j['cmd']==1004:stop.set()
        elif cmd==1004:log('stop',struct.unpack('<I',b[:4])[0],'sign',sg);stop.set()
        else:log('cmd',cmd,'sign',sg)
