"""The other tablet, for the tests: written from the description alone, so it also checks that both sides mean the same.
   peer.py one PORT        plays Tablet 1    |    peer.py two PORT FILE.pcm    plays Tablet 2, which hears that file"""
import sys,socket,struct,json,os,hmac,hashlib,base64,time,threading
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
K=bytes(range(32));t0=time.time()
def log(*a):print('PEER %.2f'%(time.time()-t0),*a,flush=True)
def mac(k,*p):
    m=hmac.new(k,digestmod=hashlib.sha256)
    for x in p:m.update(struct.pack('>I',len(x)));m.update(x)
    return m.digest()
class W:
    def __init__(s,c,one,n1,n2):
        a,b=mac(K,b'1 to 2',n1,n2),mac(K,b'2 to 1',n1,n2);s.c=c;s.f=c.makefile('rb');s.o=AESGCM(a if one else b);s.i=AESGCM(b if one else a);s.n=s.m=0;s.l=threading.Lock()
    def send(s,b):
        with s.l:e=s.o.encrypt(struct.pack('>IQ',0,s.n),b,None);s.n+=1;s.c.sendall(struct.pack('>I',len(e))+e)
    def say(s,**m):s.send(b'\0'+json.dumps(m).encode())
    def read(s):
        h=s.f.read(4)
        if len(h)<4:return None
        b=s.i.decrypt(struct.pack('>IQ',0,s.m),s.f.read(struct.unpack('>I',h)[0]),None);s.m+=1;return b
def line(c,**m):c.sendall((json.dumps(m)+'\n').encode())
def rd(c):
    b=b''
    while not b.endswith(b'\n'):
        x=c.recv(1)
        if not x:return {}
        b+=x
    return json.loads(b)
SET={"generationConfig":{"responseModalities":["AUDIO"],"speechConfig":{"voiceConfig":{"prebuiltVoiceConfig":{"voiceName":"Puck"}}}},"systemInstruction":{"parts":[{"text":"x"}]},"tools":[{"functionDeclarations":[{"name":"home"}]},{"googleSearch":{}}]}
def one(c):
    m=rd(c)
    if 'hi' not in m:log('asked to meet');return
    n1=os.urandom(16);line(c,hi=base64.b64encode(n1).decode());w=W(c,True,n1,base64.b64decode(m['hi']));w.send(b'\2');w.say(t='name');log('together')
    def ping():
        while 1:
            time.sleep(8)
            try:w.send(b'\2')
            except Exception:return
    threading.Thread(target=ping,daemon=True).start()
    if len(sys.argv)>3 and sys.argv[3]=='phone':
        def orders():
            time.sleep(12)
            for m in ({'do':'all'},{'do':'agent','name':'Aria','pic':'data:image/jpeg;base64,'+'A'*60000},{'do':'tap','i':1,'a':'Shelf light'},{'do':'tap','i':0,'a':'Pin it, so nothing else opens'}):
                orders.k=getattr(orders,'k',0)+1;m['k']=orders.k;w.say(t='phone',m=m);time.sleep(2.5)
        threading.Thread(target=orders,daemon=True).start()
    while 1:
        b=w.read()
        if b is None:log('gone');return
        if b[0]==0:
            m=json.loads(b[1:]);x=m.get('m') if m['t']=='phoned' else None
            if x:log('phoned',x['k'],'said',repr(x['said']),'name',x['agent']['name'],'picture',len(x['agent']['pic']),'rows',len(x['rows']),json.dumps(x['rows'][1])[:120]);continue
            log('gets',json.dumps(m)[:200])
            if m['t']=='setup':w.say(t='setup',id=m['id'],ok=True,key='AIzaTest-0123456789abcdef',kind=0,setup=SET)
            if m['t']=='do':w.say(t='did',id=m['id'],result='Shelf light is on.')
if sys.argv[1]=='one':
    s=socket.socket();s.setsockopt(socket.SOL_SOCKET,socket.SO_REUSEADDR,1);s.bind(('',int(sys.argv[2])));s.listen();log('waits')
    while 1:c,_=s.accept();threading.Thread(target=lambda c=c:one(c),daemon=True).start()
c=socket.create_connection(('127.0.0.1',int(sys.argv[2])));n2=os.urandom(16);line(c,hi=base64.b64encode(n2).decode());m=rd(c);log('answer',bool(m));w=W(c,False,base64.b64decode(m['hi']),n2);w.send(b'\2');stop=threading.Event()
def back():
    while 1:
        b=w.read()
        if b is None:log('gone');os._exit(0)
        if b[0]==0:
            m=json.loads(b[1:]);log('gets',json.dumps(m)[:160])
            if m['t']=='stop':stop.set()
            if m['t']=='setup':log('lent',sorted(m),'name in it','Jarvis' in json.dumps(m['setup']))
threading.Thread(target=back,daemon=True).start();time.sleep(2);w.say(t='setup',id=7,name='Jarvis',voice='Kore',said='');time.sleep(1);w.say(t='do',id='x1',args={'commands':['turn on LED','open the front door']});time.sleep(2)
p=open(sys.argv[3],'rb').read()[int(float(sys.argv[4])*32000):];w.say(t='wake',noisy=False);log('wakes it');t=time.time()
for i in range(0,min(len(p),32000*14),640):
    if stop.is_set():break
    b=p[i:i+640];x=struct.unpack('<%dh'%(len(b)//2),b);l=(sum(v*v for v in x)/max(1,len(x)))**.5
    w.send(b'\1'+struct.pack('>ffB',l,400,1 if l>400 else 0)+b);d=t+i/32000-time.time()
    if d>0:time.sleep(d)
time.sleep(12);log('end')
