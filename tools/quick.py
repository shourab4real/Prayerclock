import subprocess,array,random,sys,json,re,datetime
T='/tmp/x'
def tts(t,tempo=1,vol=.6):
    subprocess.run(['pico2wave','-l','en-US','-w',T+'.wav',t],check=True);subprocess.run(['ffmpeg','-loglevel','error','-y','-i',T+'.wav','-af',f'aresample=16000,atempo={tempo},volume={vol}','-ar','16000','-ac','1','-f','s16le',T+'.pcm'],check=True)
    x=array.array('h',open(T+'.pcm','rb').read());i=0;j=len(x)
    while i<j and abs(x[i])<200:i+=1
    while j>i and abs(x[j-1])<200:j-=1
    return x[i:j]
Z=lambda s:array.array('h',[0]*int(s*16000))
# the recording stands still while it speaks, so gaps are only listening time
LINES=[('Hey Noor.',4,1.02),('Turn on the shelf light.',12,1),('Hey Noor. Turn off the shelf light.',12,1),('Hey Noor.',4,.97),('When is Maghrib?',12,1),('Hey Noor. Why is the sky blue?',14,1),('Hey Noor, turn on the shelf light.',12,1),('Hey Noor.',4,1.05),('Turn off all the lights.',10,1)]
def make():
    random.seed(4);n=lambda x,a:array.array('h',[max(-32768,min(32767,int(v+random.gauss(0,a)))) for v in x])
    x=Z(20)
    for v in [1,.93,1.08,1.03,.96]:x+=tts('Hey Noor.',v)+Z(3)
    for t in ['Hey, how was your day today?','Hey everyone, who wants some dinner?','I am going to the store to get some milk and bread.']:x+=tts(t)+Z(3)
    open('/tmp/q0.pcm','wb').write(n(x+Z(200),6).tobytes())
    tv=array.array('h')
    for t in ['Tonight on the evening news, the city council voted to build a new bridge across the river.','Officials said that the work will begin early next year and should take about eighteen months.','In sports, the home team won again last night after a very close game that went into overtime.']:tv+=tts(t,1.05)+Z(.15)
    cues={}
    for k in (1,2):
        x=Z(16);c=[]
        for t,gap,v in LINES:x+=tts(t,v);c.append((t,len(x)/320));x+=Z(gap)
        if k==2:x=array.array('h',[max(-32768,min(32767,int(v+tv[i%len(tv)]*.13))) for i,v in enumerate(x)])
        open('/tmp/q%d.pcm'%k,'wb').write(n(x,6).tobytes());cues[k]={'c':c,'s':len(x)/16000}
    # the TV alone, with talk that sounds like its name; nobody calls it
    x=Z(12)
    for r in range(2):
        for t in ['Hey more people came to the store today.','Tonight on the evening news, the city council voted to build a new bridge.','Hey nurse, are you there?','Hey, nor did he call his mother.','Officials said that the work will begin early next year.','Hey Noah, what time is it?','They normally turn off the lights at ten.','Hey Moore, come over here and look at this.','In sports, the home team won again last night.']:x+=tts(t,1.03)+Z(.4)
    x=array.array('h',[int(v*.25) for v in x]);open('/tmp/q3.pcm','wb').write(n(x+Z(8),6).tobytes());cues[3]={'c':[],'s':len(x)/16000+8}
    json.dump(cues,open('/tmp/cues.json','w'))
def read(f):
    cues=json.load(open('/tmp/cues.json'));L=[]
    for l in open(f,errors='replace'):
        m=re.match(r'(\d\d-\d\d \d\d:\d\d:\d\d\.\d+) \S+\(\s*(\d+)\): (.*)',l)
        if m:L.append((datetime.datetime.strptime('2026-'+m[1],'%Y-%m-%d %H:%M:%S.%f'),m[2],m[3]))
    pids=[]
    for a in L:
        if a[2].startswith('POS') and a[1] not in pids:pids.append(a[1])
    for k,p in zip(('1','2','3'),pids[-3:]):
        R=[a for a in L if a[1]==p];print({'1':'--- quiet room','2':'--- with a TV playing','3':'--- only the TV: it should say nothing'}[k])
        if k=='3':
            for a in R:
                if re.match('IN woke|SEND (speak|think)|SWITCH',a[2]):print('  ',a[2][:120])
        for t,at in cues[k]['c']:
            i=next((i for i,a in enumerate(R) if a[2].startswith('POS') and int(a[2][4:])>=at),None)
            if i is None:print('  %-40s not reached'%t);continue
            o=[]
            for a in R[i:]:
                if (a[0]-R[i][0]).total_seconds()>7:break
                if not a[2].startswith('POS'):o.append('%.2f %s'%((a[0]-R[i][0]).total_seconds(),a[2][:90]))
            v=next((x for x in o if 'voice starts' in x),'?');w=next((x for x in o if 'SWITCH' in x),'')
            print('  %-40s voice %s  %s'%(t,v.split()[0],w))
if sys.argv[1]=='make':make()
elif sys.argv[1]=='long':print(int(json.load(open('/tmp/cues.json'))[sys.argv[2]]['s']+(45 if sys.argv[2]!='3' else 8)))
else:read(sys.argv[2])
