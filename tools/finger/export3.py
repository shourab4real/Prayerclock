import pickle,json,numpy as np
m=pickle.load(open('/tmp/f3d/trees.pkl','rb'));F=[];T=[];R=[];roots=[]
for p in m._predictors:
    N=p[0].nodes;roots.append(len(F))
    def go(k):
        n=N[k];i=len(F);F.append(-1 if n['is_leaf'] else int(n['feature_idx']));T.append(float('%.5g'%n['value']) if n['is_leaf'] else float('%.7g'%(n['num_threshold']+1e-6)));R.append(0)
        if not n['is_leaf']:go(int(n['left']));R[i]=len(F)-i;go(int(n['right']))
    go(0)
o={'base':float(m._baseline_prediction.ravel()[0]),'f':F,'v':T,'r':R,'t':roots}
s='/* What the judge learned: thousands of circles drawn by recorded people, near and far, slow and quick, big and small, in bright and dark pictures, and hours of everyday movement that is none.\n   Two hundred and fifty small trees of questions (f: what is asked about, or -1 for an answer; v: the limit, or the answer; r: how far to go on when it is above the limit). */\nvar LEARNED = '+json.dumps(o,separators=(',',':'))+';\n'
open('/tmp/f3d/e/learned.js','w').write(s);print('nodes',len(F),'size',len(s))
