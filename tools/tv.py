# A pretend Samsung TV for the test: tells about itself, opens apps, takes button presses over a secure line, wakes by the network signal.
import json,http.server,socketserver,threading,socket,ssl,base64,hashlib,struct,subprocess,sys,time,urllib.parse as U
S={'on':True,'app':'home','token':None,'allow':'yes','deep':False,'up':0,'tells':'1','linger':0,'deaf':'0','slow':'0','mute':'0','off':0}
APPS={'PrayrClock.PrayerClock':'clock','111299001912':'youtube','3201907018807':'netflix'}
D='/tmp/tvcert';ID='uuid:test-tv'
def log(*a):print('TV',*a,flush=True)
def turn(on):
    if S['on']==on:return
    S['on']=on;S['up']=time.time();S['app']='home';S['off']=time.time();log('is now','on' if on else 'off')
class H(http.server.BaseHTTPRequestHandler):
    def out(s,c,o):
        d=json.dumps(o).encode();s.send_response(c);s.send_header('Content-Length',str(len(d)));s.end_headers();s.wfile.write(d)
    def go(s,post):
        p=s.path
        if p.startswith('/test?'):
            for k,v in U.parse_qsl(p[6:]):
                if k=='on':turn(v=='1')
                else:S[k]=v if k!='deep' else v=='1'
            return s.out(200,S)
        if S['mute']=='1':time.sleep(3);s.connection.close();return
        if float(S['slow']):time.sleep(float(S['slow']))
        if not S['on'] and (S['deep'] or float(S['linger']) and time.time()-S['off']>float(S['linger'])):s.connection.close();return
        if p=='/api/v2/':
            d={'id':ID,'name':'[TV] Bedroom TV','type':'Samsung SmartTV','wifiMac':'aa:bb:cc:dd:ee:ff','TokenAuthSupport':'true','FrameTVSupport':'false','PowerState':'on' if S['on'] else 'standby'}
            if S['tells']!='1':del d['PowerState']
            return s.out(200,{'device':d})
        a=APPS.get(p.split('/')[-1])
        if not a:return s.out(404,{'code':404})
        if post:
            if not S['on'] or time.time()-S['up']<6 and S['up']:log('too early to open',a);return s.out(500,{})
            S['app']=a;log('opens',a);return s.out(200,{'ok':True})
        s.out(200,{'id':p.split('/')[-1],'visible':S['app']==a and S['on'],'running':True})
    def do_GET(s):s.go(False)
    def do_POST(s):s.go(True)
    def log_message(s,*a):pass
class W(socketserver.BaseRequestHandler):
    def handle(s):
        try:c=X.wrap_socket(s.request,server_side=True);s.talk(c)
        except Exception as e:log('line ended',type(e).__name__)
    def talk(s,c):
        h=b''
        while b'\r\n\r\n' not in h:
            x=c.recv(4096)
            if not x:return
            h+=x
        q=dict(U.parse_qsl(U.urlparse(h.split()[1].decode()).query));k=[l.split(b': ')[1] for l in h.split(b'\r\n') if l.lower().startswith(b'sec-websocket-key')][0]
        c.sendall(b'HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: '+base64.b64encode(hashlib.sha1(k+b'258EAFA5-E914-47DA-95CA-C5AB0DC85B11').digest())+b'\r\n\r\n')
        def say(o):
            d=json.dumps(o).encode();c.sendall(b'\x81'+(bytes([len(d)]) if len(d)<126 else b'\x7e'+struct.pack('>H',len(d)))+d)
        c.sendall(b'\x89\x02hi')
        if not S['token'] or q.get('token')!=S['token']:
            log('asks its owner about',base64.urlsafe_b64decode(q['name']+'==').decode());time.sleep(2)
            if S['allow']!='yes':say({'event':'ms.channel.unauthorized'});return
            S['token']='12345678'
        say({'event':'ms.channel.connect','data':{'token':S['token'],'clients':[{'x':'y'*200}]}})
        f=c.makefile('rb')
        while 1:
            b=f.read(2)
            if len(b)<2:return
            n=b[1]&127
            if n==126:n=struct.unpack('>H',f.read(2))[0]
            m=f.read(4);d=bytes(x^m[i%4] for i,x in enumerate(f.read(n)))
            if b[0]&15==10:log('pong');continue
            if b[0]&15==8:return
            p=json.loads(d)['params'];log(p['Cmd'],p['DataOfCmd'])
            if p['DataOfCmd']=='KEY_POWER' and p['Cmd']=='Click':turn(not S['on'])
class T(socketserver.ThreadingMixIn,http.server.HTTPServer):allow_reuse_address=True;daemon_threads=True
class V(socketserver.ThreadingTCPServer):allow_reuse_address=True;daemon_threads=True
subprocess.run(['openssl','req','-x509','-newkey','rsa:2048','-nodes','-keyout',D+'.key','-out',D+'.crt','-days','9','-subj','/CN=SmartViewSDK'],check=True,capture_output=True)
X=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER);X.load_cert_chain(D+'.crt',D+'.key')
threading.Thread(target=V(('',8002),W).serve_forever,daemon=True).start()
def wake():
    u=socket.socket(socket.AF_INET,socket.SOCK_DGRAM);u.bind(('',9))
    while 1:
        d=u.recv(200)
        if d==b'\xff'*6+bytes.fromhex('aabbccddeeff')*16 and not S['on'] and S['deaf']!='1':log('gets the wake signal');turn(True)
threading.Thread(target=wake,daemon=True).start()
log('ready');T(('',8001),H).serve_forever()
