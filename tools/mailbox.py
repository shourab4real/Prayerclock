"""A pretend ntfy for the tests: keeps notes per topic and streams them; also serves the live page."""
import http.server,json,sys,time,threading,os
T={};L=threading.Condition()
class H(http.server.BaseHTTPRequestHandler):
    def log_message(s,*a):pass
    def do_POST(s):
        b=s.rfile.read(int(s.headers['Content-Length'])).decode();t=s.path.split('?')[0].strip('/')
        with L:m={'id':'%d'%time.time_ns(),'time':int(time.time()),'event':'message','topic':t,'message':b};T.setdefault(t,[]).append(m);L.notify_all()
        print(time.strftime('%X'),t[:8],len(b),flush=True);assert len(b)<=4096
        r=json.dumps(m).encode();s.send_response(200);s.send_header('Access-Control-Allow-Origin','*');s.send_header('Content-Length',str(len(r)));s.end_headers();s.wfile.write(r)
    def do_GET(s):
        p=s.path.split('?')[0].strip('/').split('/')
        if len(p)<2:
            b=open(os.path.dirname(os.path.abspath(__file__))+'/../live/index.html','rb').read();s.send_response(200);s.send_header('Content-Type','text/html');s.send_header('Content-Length',str(len(b)));s.end_headers();s.wfile.write(b);return
        sse=p[1]=='sse';s.send_response(200);s.send_header('Access-Control-Allow-Origin','*');s.send_header('Content-Type','text/event-stream' if sse else 'application/x-ndjson');s.end_headers();n=0
        try:
            s.wfile.write(b'event: open\ndata: {"event":"open"}\n\n' if sse else b'{"event":"open"}\n');s.wfile.flush()
            while 1:
                with L:
                    if len(T.get(p[0],[]))<=n:L.wait(5)
                    new=T.get(p[0],[])[n:];n+=len(new)
                for m in new:s.wfile.write((('data: %s\n\n' if sse else '%s\n')%json.dumps(m)).encode())
                if not new:s.wfile.write(b'event: keepalive\ndata: {"event":"keepalive"}\n\n' if sse else b'{"event":"keepalive"}\n')
                s.wfile.flush()
        except OSError:pass
http.server.ThreadingHTTPServer(('0.0.0.0',int(sys.argv[1])),H).serve_forever()
