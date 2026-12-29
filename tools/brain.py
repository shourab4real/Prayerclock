# A pretend Google for the test: checks the request and answers in pieces like the real one.
import json,http.server,time
class H(http.server.BaseHTTPRequestHandler):
    protocol_version='HTTP/1.1'
    def out(s,c,r):
        d=json.dumps(r).encode();s.send_response(c);s.send_header('Content-Length',str(len(d)));s.end_headers();s.wfile.write(d)
    def do_GET(s):print('warm-up from',s.client_address[1],flush=True);s.out(200,{'name':'m'})
    def do_POST(s):
        b=json.loads(s.rfile.read(int(s.headers['Content-Length'])));k=s.headers.get('x-goog-api-key','');t=b['contents'][-1]['parts'][0]['text'];m=s.path.split('/')[-1]
        print(m,'key ok' if k.startswith('GOOD') else 'key wrong','turns',len(b['contents']),'system' if 'systemInstruction' in b else '-',t,'line',s.client_address[1],flush=True)
        if not k.startswith('GOOD'):return s.out(400,{'error':{'code':400,'message':'API key not valid. Please pass a valid API key.','details':[{'reason':'API_KEY_INVALID'}]}})
        if '3.5' in m and 'moon' in t:return s.out(429,{'error':{'code':429}})
        if 'tools' in b:return s.out(200,{'candidates':[{'content':{'parts':[{'text':'The Lions won 24 to 17 on Sunday. [1] They play again on January 3.'}]},'groundingMetadata':{'webSearchQueries':['Detroit Lions score']}}]})
        P=['DO: look up',' Detroit Lions latest score'] if 'lion' in t.lower() else ['DO: turn',' on Shelf light'] if 'dark' in t else ['You said ',t+'. That','\'s a really good one, my friend. I like',' it a lot. What made you',' think of it?']
        s.send_response(200);s.send_header('Content-Type','text/event-stream');s.send_header('Transfer-Encoding','chunked');s.end_headers()
        def bit(x):
            d=('data: '+json.dumps(x)+'\r\n\r\n').encode();s.wfile.write(b'%x\r\n'%len(d)+d+b'\r\n');s.wfile.flush()
        time.sleep(.4);bit({'candidates':[{'content':{'role':'model','parts':[{'text':'hidden','thought':True}]}}]})
        for p in P:bit({'candidates':[{'content':{'role':'model','parts':[{'text':p}]}}]});time.sleep(.5)
        bit({'candidates':[{'finishReason':'STOP'}]});s.wfile.write(b'0\r\n\r\n')
    def log_message(s,*a):pass
class T(http.server.ThreadingHTTPServer):daemon_threads=True
T(('',8778),H).serve_forever()
