# teaches the judge: from what the finder measures to "is somebody drawing a circle, and which way"
import json,glob,os,sys,numpy as np,pickle
sys.path.insert(0,'/tmp/f3d')
D=os.environ.get('OUT','/tmp/f3d/feat')+'/'
def vec(L,st,d):
    """what the four views say about one way around (d = +1 or -1)"""
    o=np.zeros(4*35+5+1,np.float32);opp=np.zeros(4)
    for p in L:
        l=p[0];q=p[3];un=1<<l
        if q*d<0:opp[l]=max(opp[l],abs(q));continue
        b=l*35
        if o[b]:continue
        o[b]=1;o[b+1]=abs(q);o[b+2]=p[6];o[b+3]=np.log1p(p[4]/un)/5
        for k,x in enumerate(p[5]):
            c=b+4+k*6
            if x:
                o[c]=max(0,(x[0]-.5)*2);o[c+1]=x[1];o[c+2]=max(-4,min(4,x[2]*d))/2;o[c+3]=min(2,x[4])/2;o[c+4]=min(4,x[5])/4;o[c+5]=np.log1p(x[3]/un)/3
    for l in range(4):o[l*35+34]=opp[l]
    o[140]=np.log1p(st[0])/2;o[141:145]=np.sqrt(st[1:5]);o[145]=1 if L else 0
    return o
def load(f):
    R=[];S=-1;meta=None
    for l in open(f):
        r=json.loads(l)
        if r[0]=='scene':S+=1;meta=r;continue
        R.append((S,r[0],r[1],r[2],r[3],meta))
    return R
if __name__=='__main__':
    X=[];Y=[];G=[];Wt=[];src=[]
    fs=sorted(glob.glob(D+'s_*'))+sorted(glob.glob(D+'b_*'))
    for gi,f in enumerate(fs):
        try:R=load(f)
        except Exception as e:continue
        n=os.path.basename(f);circ=n.startswith('s_circle');lastT=-9e9;lastS=-1
        for S,t,L,tr,st,me in R:
            if S!=lastS:lastS=S;lastT=-9e9
            if circ and tr:lastT=t
            if not L and np.random.random()>.05:continue
            for d in(1,-1):
                y=0
                if circ and tr:
                    if tr[0]==d:
                        if tr[1]>=.62 and tr[2]>=.3:y=1
                        else:continue
                    elif tr[1]<.62:continue
                elif circ and t-lastT<700:continue
                v=vec(L,st,d)
                if not v[[0,35,70,105]].any():continue
                X.append(v);Y.append(y);G.append(gi);src.append(0 if circ else 1 if n.startswith('s_') else 2)
        if gi%100==0:print(gi,len(fs),len(X),flush=True)
    np.savez_compressed('/tmp/f3d/data.npz',X=np.array(X),Y=np.array(Y),G=np.array(G),src=np.array(src));print(len(X),np.mean(Y),np.bincount(src))
