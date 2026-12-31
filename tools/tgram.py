"""A pretend Telegram for the tests: one bot, one owner who taps Start; keeps what is sent."""
import http.server,json,sys,time,re,os,threading
O=sys.argv[2];T='123456789:AAH-abcdefghijklmnopqrstuvwxyz_0123';t0=time.time();S={'code':None,'gave':False,'n':0,'say':[],'u':20,'link':'','edits':0,'sizes':set()}
def log(*a):print('%.1f'%(time.time()-t0),*a,flush=True)
class H(http.server.BaseHTTPRequestHandler):
    protocol_version='HTTP/1.1'
    def log_message(s,*a):pass
    def out(s,o,c=200):b=json.dumps(o).encode();s.send_response(c);s.send_header('Content-Type','application/json');s.send_header('Content-Length',str(len(b)));s.end_headers();s.wfile.write(b)
    def do_GET(s): # the owner taps Start: /tap/CODE; or writes: /say/TEXT, /old/TEXT (long ago), /stranger/TEXT; /link gives the last link
        import urllib.parse
        w=s.path.strip('/').split('/')
        if w[0]=='link':return s.out({'link':S['link'],'edits':S['edits'],'pictures':len(S['sizes'])})
        if w[0] in('say','old','stranger'):
            t=urllib.parse.unquote(w[1]);S['u']+=1;log('OWNER SAYS' if w[0]!='stranger' else 'STRANGER SAYS',t,'(an hour ago)' if w[0]=='old' else '');S['say'].append({'update_id':S['u'],'message':{'text':t,'date':int(time.time())-(3600 if w[0]=='old' else 0),'chat':{'id':666 if w[0]=='stranger' else 4242,'type':'private','first_name':'X'}}});return s.out({'ok':True})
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
                A+=[x for x in S['say'] if x['update_id']>=u.get('offset',0)]
                time.sleep(.2)
            return s.out({'ok':True,'result':A})
        if w=='sendMessage':u=json.loads(b);log('MESSAGE to',u['chat_id'],'quiet' if u.get('disable_notification') else 'RINGS',repr(u['text']),json.dumps(u.get('reply_markup',''))[:150]);k=u.get('reply_markup',{}).get('inline_keyboard');S['link']=k[0][0]['url'] if k else S['link'];return s.out({'ok':True,'result':{'message_id':5}})
        if w=='editMessageMedia':
            S['edits']+=1;S['sizes'].add(len(b))
            if S['edits']<4:log(w,len(b)//1000,'kB',re.search(rb'name="media"\r\n\r\n([^\r]+)',b).group(1).decode()[:140],'has picture',b'\xff\xd8' in b)
            return s.out({'ok':True,'result':{'message_id':77}})
        if w in('sendPhoto','sendVideo'):
            cut=re.search('boundary=(.+)',s.headers['Content-Type']).group(1).encode();P={}
            for p in b.split(b'--'+cut)[1:-1]:
                h,d=p.split(b'\r\n\r\n',1);P[re.search(rb'name="([^"]+)"',h).group(1).decode()]=d[:-2]
            S['n']+=1;k='photo' if w=='sendPhoto' else 'video';f=O+'/tg%d.%s'%(S['n'],'jpg' if k=='photo' else 'mp4');open(f,'wb').write(P[k]);log(w,'to',P['chat_id'].decode(),'quiet' if P['disable_notification']==b'true' else 'RINGS',repr(P['caption'].decode()),len(P[k])//1000,'kB',f.split('/')[-1]);return s.out({'ok':True,'result':{'message_id':77}})
        log(w);s.out({'ok':True,'result':True})
http.server.ThreadingHTTPServer(('0.0.0.0',int(sys.argv[1])),H).serve_forever()
