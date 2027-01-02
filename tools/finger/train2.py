# the lessons from feat2
import os;os.environ['OUT']='/tmp/f3d/feat2'
import json,glob,sys,numpy as np
sys.path.insert(0,'/tmp/f3d')
from train import vec,load,D
import zlib
X=[];Y=[];G=[];src=[];fs=sorted(glob.glob(D+'s_*'))+sorted(glob.glob(D+'b_*'));np.random.seed(4)
for gi,f in enumerate(fs):
    try:R=load(f)
    except Exception as e:continue
    n=os.path.basename(f);circ=n.startswith('s_circle');kind=0 if circ else 1 if n.startswith('s_') else 2;lastT=-9e9;lastS=-1
    for S,t,L,tr,st,me in R:
        if S!=lastS:lastS=S;lastT=-9e9
        if circ and tr:lastT=t
        if not L:continue
        if kind and np.random.random()>.6:continue
        for d in(1,-1):
            y=0
            if circ and tr:
                if tr[0]==d:
                    if tr[1]>=.65 and tr[2]>=.3:y=1
                    else:continue
                elif tr[1]<.65:continue
            elif circ and t-lastT<700:continue
            v=vec(L,st,d)
            if not v[[0,35,70,105]].any():continue
            X.append(v);Y.append(y);G.append(gi);src.append(kind)
X=np.array(X,np.float32);np.savez('/tmp/f3d/data2.npz',X=X,Y=np.array(Y,np.int8),G=np.array(G,np.int32),src=np.array(src,np.int8));print(len(fs),X.shape,np.mean(Y),np.bincount(src))
