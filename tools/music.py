"""A pretend Google login, playlists and YouTube player for the tests. python3 tools/music.py PORT"""
import json, sys, time, urllib.parse as U
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
S = {'in': 0, 'polls': 0, 'mode': '', 'extra': 0, 'bad': 0, 'revoked': 0, 'refresh': 0}
JS = r'''
window.YT={Player:function(id,o){var me=this,n=document.getElementById(id),T,ac=null,q=[],qi=0;n.style.background='#235';n.style.color='#fff';n.textContent='player '+o.playerVars.origin+' '+location.href;
function say(s){console.log('TILE '+s)}function st(s){me.s=s;o.events.onStateChange({data:s})}
function beep(on){try{ac=ac||new AudioContext();if(on){me.o=ac.createOscillator();me.g=ac.createGain();me.o.frequency.value=80;me.o.connect(me.g);me.g.connect(ac.destination);me.o.start()}else if(me.o){me.o.stop();me.o=null}}catch(e){say(e)}}
function load(v,t){me.v=v;beep(false);clearTimeout(T);n.textContent=v+' '+innerWidth+'x'+innerHeight;if(/BLOCK/.test(v)){setTimeout(function(){st(-1);o.events.onError({data:150})},200);return}st(3);setTimeout(function(){beep(true);st(1);T=setTimeout(function(){if(q.length&&qi<q.length-1)load(q[++qi]);else{beep(false);st(0)}},window.LONG||6000)},200)}
me.loadVideoById=function(v,t){say('load '+v+' at '+(t||0));q=[];load(v)};me.loadPlaylist=function(x){say('list '+x.list);if(/ownonly/.test(x.list)){st(3);setTimeout(function(){st(-1);o.events.onError({data:150})},300);return}q=['LINKSONG0_1','LINKSONG0_2','LINKSONG0_3'];qi=0;load(q[0])};
me.T0=Date.now();me.getCurrentTime=function(){return me.at||0+(Date.now()-me.T0)/1000};me.getDuration=function(){return 200};me.seekTo=function(t){say('seek '+t);me.at=t};me.playVideo=function(){say('play');beep(true);st(1)};me.pauseVideo=function(){say('pause');beep(false);clearTimeout(T);st(2)};me.setVolume=function(v){say('volume '+v)};me.getPlaylist=function(){return q};me.getVideoData=function(){return{video_id:me.v||'',title:'T '+me.v,author:'A'}};
setTimeout(function(){o.events.onReady({target:me})},150)}};setTimeout(function(){onYouTubeIframeAPIReady()},50);'''
L = [('PLdriving001', 'Driving', 60), ('PLchill00001', 'Chill', 3), ('PLempty00001', 'Empty', 0)]
def songs(p): n = dict([(a, c) for a, _, c in L] + [('LL', 5)])[p] + (S['extra'] if p == 'PLchill00001' else 0); return [('BLOCKED%04d' % i if i == 1 else 'SONG%s%05d' % (p[2:4], i), i) for i in range(n)]
MINE = [('PLgym0000001', 'Gym mix', 45), ('PLnight00001', 'Night &amp; day', 3), ('PLempty00009', 'Empty', 0)] + [('PLmore%06d' % i, 'More %d' % i, 2) for i in range(30)]
SIDE = '<ytd-guide-renderer><a href="/playlist?list=LL">Liked videos</a><a href="/playlist?list=PLside000001"><h3>Side</h3></a></ytd-guide-renderer>'
# built like YouTube's own pages: a picture link, a heading with a link, small print; more is added when it is scrolled down
PAGE = '<!doctype html><title>YouTube</title><body style="margin:0"><div>YouTube Home Shorts Subscriptions Library History</div>%s%s<main id=m></main><div id=e style="height:900px"></div><script>var A=%s,n=0;function more(){for(var i=0;i<20&&n<A.length;i++,n++){var d=document.createElement("div");d.innerHTML=A[n];m.appendChild(d.firstChild)}}setTimeout(more,900);addEventListener("scroll",function(){setTimeout(more,500)})</script>'
def card(i, n, c): return '<div><a href="/watch?v=abcdefghijk&list=%s&pp=x"><span>%d videos</span></a><div><h3 title="x"><a href="/watch?v=abcdefghijk&list=%s"><span>%s</span></a></h3><a href="/@me">Private</a><a href="/playlist?list=%s">View full playlist</a></div></div>' % (i, c, i, n, i)
def row(k, i): return '<div><a href="/watch?v=SONG%s%05d&list=%s&index=%d&pp=x"><span>3:%02d</span></a><div><h3><a href="/watch?v=SONG%s%05d&list=%s&index=%d">%s</a></h3><a href="/@a"></a><a href="/@a">Artist %d - Topic</a><span>582K 9mo ago</span></div></div>' % (k[2:4], i, k, i + 1, i, k[2:4], i, k, i + 1, '[Private video]' if i == 1 else 'Song %d' % (i + 1), i)
class H(BaseHTTPRequestHandler):
    def log_message(self, *a): pass
    def send(self, o, code=200, kind='application/json'):
        b = o.encode() if isinstance(o, str) else json.dumps(o).encode(); self.send_response(code); self.send_header('Content-Type', kind); self.send_header('Content-Length', str(len(b))); self.end_headers(); self.wfile.write(b)
    def do_GET(self): self.go({})
    def do_POST(self): self.go(dict(U.parse_qsl(self.rfile.read(int(self.headers.get('Content-Length', 0))).decode())))
    def go(self, f):
        u = U.urlsplit(self.path); q = dict(U.parse_qsl(u.query)); p = u.path; print(self.command, p, {k: v for k, v in list(q.items()) + list(f.items()) if k in ('mine', 'playlistId', 'pageToken', 'grant_type', 'url')}, flush=True)
        if p == '/signin': S['in'] = 1; return self.send('<script>setTimeout(function(){history.pushState({},"","/feed/playlists?app=desktop")},1500)</script>signing in', kind='text/html')
        if p == '/feed/playlists': return self.send(PAGE % (SIDE, '' if S['in'] else '<a href="https://accounts.google.com/ServiceLogin?x">Sign in</a>', json.dumps([card(i, n, c) for i, n, c in MINE] if S['in'] else [])), kind='text/html')
        if p == '/playlist': k = q['list']; n = dict((i, c) for i, _, c in MINE).get(k, 5); return self.send(PAGE % (SIDE, '', json.dumps([row(k, i) for i in range(n)])), kind='text/html')
        if p == '/set': S.update({k: int(v) if v.isdigit() else v for k, v in q.items()}); return self.send(S)
        if p == '/iframe_api': return self.send(JS, kind='text/javascript')
        if p == '/device/code':
            if not f['client_id'].startswith('123-abc'): return self.send({'error': 'invalid_client'}, 401)
            S['polls'] = 0; return self.send({'device_code': 'DC', 'user_code': 'GQVQ-JKEC', 'verification_url': 'https://www.google.com/device', 'expires_in': 1800, 'interval': 1})
        if p == '/token':
            if f['grant_type'] == 'refresh_token': S['refresh'] += 1; return self.send({'error': 'invalid_grant'}, 400) if S['mode'] == 'ended' else self.send({'access_token': 'AT', 'expires_in': 3600, 'scope': 'x/youtube.readonly'})
            S['polls'] += 1
            if S['polls'] < 5: return self.send({'error': 'authorization_pending'}, 428)
            S['mode'] = ''; return self.send({'access_token': 'AT', 'refresh_token': 'RT', 'expires_in': 3600, 'scope': 'https://www.googleapis.com/auth/youtube.readonly'})
        if p == '/revoke': S['revoked'] += 1; return self.send({})
        if p == '/oembed' or p == '/' and 'format' in q:
            x = q['url']; return self.send({'error': 'x'}, 401) if 'PRIVATE' in x else self.send({'title': 'Linked list' if 'list=' in x else 'Name of ' + x[-1], 'author_name': 'Someone - Topic'})
        if self.headers.get('Authorization') != 'Bearer AT': return self.send({'error': {'message': 'no'}}, 401)
        if p == '/playlists': return self.send({'items': [{'id': a, 'snippet': {'title': b}, 'contentDetails': {'itemCount': c}} for a, b, c in L]})
        if p == '/playlistItems' and q['playlistId'] == 'LL' and q['maxResults'] == '1': return self.send({'pageInfo': {'totalResults': 214}, 'items': [{'id': 'x'}]})
        if p == '/playlistItems':
            a = songs(q['playlistId']); i = int(q.get('pageToken', 0)); r = {'items': [{'snippet': {'title': 'Song %d' % (n + 1), 'videoOwnerChannelTitle': 'Artist %d - Topic' % n, 'resourceId': {'videoId': v}}} for v, n in a[i:i + 50]] + [{'snippet': {'title': 'Private video', 'resourceId': {'videoId': 'GONE'}}}]}
            if i + 50 < len(a): r['nextPageToken'] = str(i + 50)
            return self.send(r)
        if p == '/videos': return self.send({'items': [{'id': v, 'contentDetails': {'duration': 'PT3M%dS' % (k % 60)}, 'status': {'embeddable': True}} for k, v in enumerate(q['id'].split(','))]})
        self.send({}, 404)
ThreadingHTTPServer(('0.0.0.0', int(sys.argv[1])), H).serve_forever()
