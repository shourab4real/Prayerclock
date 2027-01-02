import numpy as np,pickle
from sklearn.ensemble import HistGradientBoostingClassifier as HGB
Z=np.load('/tmp/f3d/data2.npz');X,Y,src=Z['X'],Z['Y'],Z['src'];V=np.load('/tmp/f3d/cacheV.npy');bad=~V[:,[0,35,70,105]].any(1)
q=(src!=1)|(np.random.RandomState(77).rand(len(X))<.1);print(q.sum())
m=HGB(max_iter=250,learning_rate=.08,max_leaf_nodes=31,l2_regularization=3,min_samples_leaf=100,random_state=7,early_stopping=False).fit(X[q],Y[q]);pickle.dump(m,open('/tmp/f3d/trees.pkl','wb'))
import json;k=np.random.RandomState(1).choice(len(V),600,replace=False);k=k[~bad[k]];json.dump({'x':V[k].tolist(),'p':m.predict_proba(V[k])[:,1].tolist()},open('/tmp/f3d/check.json','w'))
