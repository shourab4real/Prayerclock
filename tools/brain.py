# A pretend Google for the test: checks the request and answers like the real one.
import json,http.server
class H(http.server.BaseHTTPRequestHandler):
    def do_POST(s):
        b=json.loads(s.rfile.read(int(s.headers['Content-Length'])));k=s.headers.get('x-goog-api-key','');t=b['contents'][-1]['parts'][0]['text'];m=s.path.split('/')[-1]
        print(m,'key ok' if k.startswith('GOOD') else 'key wrong','turns',len(b['contents']),'system' if 'systemInstruction' in b else '-',t,flush=True)
        if not k.startswith('GOOD'):c,r=400,{'error':{'code':400,'message':'API key not valid. Please pass a valid API key.','details':[{'reason':'API_KEY_INVALID'}]}}
        elif '3.5' in m and 'moon' in t:c,r=429,{'error':{'code':429}}
        elif 'dark' in t:c,r=200,{'candidates':[{'content':{'role':'model','parts':[{'text':'DO: turn on Shelf light'}]}}]}
        else:c,r=200,{'candidates':[{'content':{'role':'model','parts':[{'text':'hidden','thought':True},{'text':"You said "+t+". That's a good one. What made you think of it?"}]},'finishReason':'STOP'}]}
        d=json.dumps(r).encode();s.send_response(c);s.send_header('Content-Length',str(len(d)));s.end_headers();s.wfile.write(d)
    def log_message(s,*a):pass
http.server.HTTPServer(('',8778),H).serve_forever()
