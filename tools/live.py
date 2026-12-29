"""A pretend Google live voice for the tests: takes the setup, listens to a turn, does a job or talks back."""
import socketserver,struct,base64,hashlib,json,sys,time,math,threading
PORT=int(sys.argv[1]) if len(sys.argv)>1 else 8011;REFUSE=sys.argv[2] if len(sys.argv)>2 else ''
t0=time.time()
def log(*a):print('%.2f'%(time.time()-t0),*a,flush=True)
class H(socketserver.StreamRequestHandler):
    def rd(s):
        out=b''
        while 1:
            h=s.rfile.read(2)
            if len(h)<2:return None
            n=h[1]&127
            if n==126:n=struct.unpack('>H',s.rfile.read(2))[0]
            elif n==127:n=struct.unpack('>Q',s.rfile.read(8))[0]
            k=s.rfile.read(4);d=s.rfile.read(n);d=(int.from_bytes(d,'big')^int.from_bytes((k*(n//4+1))[:n],'big')).to_bytes(n,'big') if n else b''
            if h[0]&15==8:return None
            if h[0]&15 in(9,10):continue
            out+=d
            if h[0]&128:return json.loads(out)
    def fr(s,k,b):
        n=len(b);s.wfile.write(bytes([128|k])+(bytes([n]) if n<126 else b'\x7e'+struct.pack('>H',n) if n<65536 else b'\x7f'+struct.pack('>Q',n))+b)
    def wr(s,o):
        with s.lk:s.fr(2,json.dumps(o).encode())
    def talk(s,text,sec,turn):
        time.sleep(.35);n=0
        for w in text.split():
            if s.turn!=turn:return
            s.wr({'serverContent':{'outputTranscription':{'text':' '+w}}})
        while n<sec*24000:
            if s.turn!=turn:log('   stopped talking');return
            b=struct.pack('<2400h',*[int(3000*math.sin((n+i)*.06)) for i in range(2400)]);n+=2400
            s.wr({'serverContent':{'modelTurn':{'parts':[{'inlineData':{'mimeType':'audio/pcm;rate=24000','data':base64.b64encode(b).decode()}}]}}});time.sleep(.02)
        s.wr({'serverContent':{'generationComplete':True}});s.wr({'serverContent':{'turnComplete':True}})
    def handle(s):
        s.lk=threading.Lock();s.turn=0;req=s.rfile.readline().decode();h={}
        while 1:
            l=s.rfile.readline().decode().strip()
            if not l:break
            a,b=l.split(':',1);h[a.lower()]=b.strip()
        s.wfile.write(('HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: '+base64.b64encode(hashlib.sha1((h['sec-websocket-key']+'258EAFA5-E914-47DA-95CA-C5AB0DC85B11').encode()).digest()).decode()+'\r\n\r\n').encode())
        m=s.rd();u=(m or {}).get('setup')
        if not u:return
        tools=[list(t)[0] for t in u.get('tools',[])];log('SETUP',u['model'],tools,'key ok' if 'key=AIza' in req else 'key '+req[-20:-10],'voice',u['generationConfig'].get('speechConfig',{}).get('voiceConfig',{}).get('prebuiltVoiceConfig',{}).get('voiceName'),'words',len(json.dumps(u.get('systemInstruction',''))))
        if u['model'].split('/')[1] in REFUSE.split(','):s.fr(8,struct.pack('>H',1008)+b'model not found');return
        time.sleep(.15);s.wr({'setupComplete':{}});aud=0;on=False;n=0;pcm=b''
        try:
            while 1:
                m=s.rd()
                if m is None:log('CLOSED');return
                r=m.get('realtimeInput')
                if r:
                    if 'text' in r:log('TEXT',r['text']);s.turn+=1;threading.Thread(target=s.talk,args=('Hi, how do I sound?',1,s.turn),daemon=True).start()
                    if 'activityStart' in r:
                        s.turn+=1;on=True;pcm=b'';log('START')
                        s.wr({'serverContent':{'interrupted':True}}) if s.turn>1 else None
                    if 'audio' in r:
                        if not on:log('AUDIO WHILE NOT TALKING')
                        pcm+=base64.b64decode(r['audio']['data'])
                    if 'activityEnd' in r:
                        on=False;n+=1;x=struct.unpack('<%dh'%(len(pcm)//2),pcm);log('END turn',n,'%.2f s'%(len(x)/16000),'loud',max(map(abs,x or [0])))
                        s.wr({'serverContent':{'inputTranscription':{'text':'Hey Noor, turn '+str(n)}}})
                        if n==1:s.wr({'toolCall':{'functionCalls':[{'id':'c1','name':'home','args':{'commands':['turn on Shelf light','turn on the Bathroom Light','turn off Shelf light in 10 minutes','fly to the moon']}}]}})
                        elif n==4:s.wr({'toolCall':{'functionCalls':[{'id':'e','name':'end_conversation','args':{}}]}})
                        else:threading.Thread(target=s.talk,args=('That is a long story about the sky and the sea.' if n==2 else 'Sure.',6 if n==2 else 1,s.turn),daemon=True).start()
                r=m.get('toolResponse')
                if r:
                    log('JOB',json.dumps(r['functionResponses'][0]['response'])[:300])
                    if r['functionResponses'][0]['name']=='home':threading.Thread(target=s.talk,args=('Done.',.8,s.turn),daemon=True).start()
        except Exception as e:log('gone',type(e).__name__)
class S(socketserver.ThreadingTCPServer):allow_reuse_address=True;daemon_threads=True
log('ready');S(('',PORT),H).serve_forever()
