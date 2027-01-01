"""A pretend PeerJS service for the tests, with the real one's strict rule about what a note may hold; also serves the live page."""
import asyncio,json,sys,os
from aiohttp import web,WSMsgType
P={};F={'OFFER':{'sdp','type','connectionId','metadata'},'ANSWER':{'sdp','type','connectionId'},'CANDIDATE':{'candidate','type','connectionId'}}
async def ws(r):
    w=web.WebSocketResponse();await w.prepare(r);i=r.query['id'];assert r.query['key']=='peerjs' and r.query['token'];P[i]=w;print('open',i[:6],flush=True);await w.send_str('{"type":"OPEN"}')
    async for m in w:
        if m.type!=WSMsgType.TEXT:break
        o=json.loads(m.data);t=o['type']
        if t=='HEARTBEAT':continue
        if t not in F or set(o['payload'])-F[t] or t!='CANDIDATE' and not o['payload']['sdp']['sdp'].startswith('v=0'):print('REFUSED',t,flush=True);await w.close(code=1008);break
        print(i[:6],t,len(m.data),flush=True);d=P.get(o['dst'])
        if d is None or d.closed:
            if t=='OFFER':await asyncio.sleep(2);await w.send_str(json.dumps({'type':'EXPIRE','src':o['dst'],'dst':i}))
            continue
        o['src']=i;await d.send_str(json.dumps(o))
    if P.get(i) is w:P.pop(i)
    print('gone',i[:6],flush=True);return w
async def page(r):return web.FileResponse(os.path.dirname(os.path.abspath(__file__))+'/../live/index.html')
a=web.Application();a.add_routes([web.get('/',page),web.get('/peerjs',ws)]);web.run_app(a,port=int(sys.argv[1]),print=None)
