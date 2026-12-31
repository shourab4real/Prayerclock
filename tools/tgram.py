"""A pretend Telegram for the tests: one bot, one owner who taps Start; keeps what is sent."""
import http.server,json,sys,time,re,os,threading
O=sys.argv[2];T='123456789:AAH-abcdefghijklmnopqrstuvwxyz_0123';t0=time.time();S={'code':None,'gave':False,'n':0}
def log(*a):print('%.1f'%(time.time()-t0),*a,flush=True)
class H(http.server.BaseHTTPRequestHandler):
    protocol_version='HTTP/1.1'
    def log_message(s,*a):pass
    def out(s,o,c=200):b=json.dumps(o).encode();s.send_response(c);s.send_header('Content-Type','application/json');s.send_header('Content-Length',str(len(b)));s.end_headers();s.wfile.write(b)
    def do_GET(s): # the owner taps Start: /tap/CODE
        S['code']=s.path.split('/')[-1];log('OWNER TAPS START');s.out({'ok':True})
    def do_POST(s):
        n=int(s.headers.get('Content-Length') or 0);b=s.rfile.read(n);m=re.match(r'/bot([^/]+)/(\w+)',s.path);tok,w=m.groups()
        if tok!=T:log('WRONG CODE',w);return s.out({'ok':False,'error_code':401,'description':'Unauthorized'},401)
        if w=='getMe':log(w);return s.out({'ok':True,'result':{'id':1,'is_bot':True,'username':'my_room_bot'}})
        if w=='getUpdates':
            u=json.loads(b);e=time.time()+min(u.get('timeout',0),20);A=[]
            while time.time()<e and not A:
                if S['code'] and not S['gave']:
                    S['gave']=True;A=[{'update_id':7,'message':{'text':'/start wrong','chat':{'id':666,'type':'private','first_name':'Stranger'}}},{'update_id':8,'message':{'text':'/start '+S['code'],'chat':{'id':4242,'type':'private','first_name':'Sho'}}}]
                time.sleep(.2)
            return s.out({'ok':True,'result':A})
        if w=='sendMessage':u=json.loads(b);log('MESSAGE to',u['chat_id'],'quiet' if u.get('disable_notification') else 'RINGS',repr(u['text']));return s.out({'ok':True,'result':{}})
        if w in('sendPhoto','sendVideo'):
            cut=re.search('boundary=(.+)',s.headers['Content-Type']).group(1).encode();P={}
            for p in b.split(b'--'+cut)[1:-1]:
                h,d=p.split(b'\r\n\r\n',1);P[re.search(rb'name="([^"]+)"',h).group(1).decode()]=d[:-2]
            S['n']+=1;k='photo' if w=='sendPhoto' else 'video';f=O+'/tg%d.%s'%(S['n'],'jpg' if k=='photo' else 'mp4');open(f,'wb').write(P[k]);log(w,'to',P['chat_id'].decode(),'quiet' if P['disable_notification']==b'true' else 'RINGS',repr(P['caption'].decode()),len(P[k])//1000,'kB',f.split('/')[-1]);return s.out({'ok':True,'result':{}})
        log(w);s.out({'ok':True,'result':True})
http.server.ThreadingHTTPServer(('0.0.0.0',int(sys.argv[1])),H).serve_forever()
