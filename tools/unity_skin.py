"""Bake Unity 2018 prefab bones + animation curves to vertex frames. Requires NumPy."""
import re, struct
import numpy as np

def vector(s):
    return np.array([float(x.split(':')[1]) for x in s.strip('{}').split(',')])

def matrix(pos,q,scale):
    x,y,z,w=q/np.linalg.norm(q)
    m=np.eye(4)
    m[:3,:3]=np.array([[1-2*(y*y+z*z),2*(x*y-z*w),2*(x*z+y*w)],
                       [2*(x*y+z*w),1-2*(x*x+z*z),2*(y*z-x*w)],
                       [2*(x*z-y*w),2*(y*z+x*w),1-2*(x*x+y*y)]])*scale
    m[:3,3]=pos
    return m

def tracks(clip):
    result={}
    for channel in ['Position','Rotation','Scale']:
        section=clip.split('  m_'+channel+'Curves:')[1].split('\n  m_')[0]
        for data in section.split('  - curve:')[1:]:
            path=re.search(r'\n    path: (.*)',data)
            if not path:continue
            keys=re.findall(r'time: (\S+)\s+value: (\{.*?\})',data)
            if not keys:continue
            result[path[1],channel]=([float(t) for t,v in keys],np.array([vector(v) for t,v in keys]).T)
    return result

def bake(prefab,mesh,guid,clip,speed):
    bones=re.search(guid+r', type: 2\}\n  m_Bones:\n((?:  - \{fileID: \d+\}\n)+)',prefab)
    if not bones:return
    bones=re.findall('fileID: (\\d+)',bones[1])
    bind=np.array([float(x) for x in re.findall(r'e\d\d: (\S+)',mesh.split('  m_BindPose:')[1].split('  m_BoneNameHashes')[0])]).reshape(-1,4,4)
    if len(bind)!=len(bones):return
    names={}; nodes={}
    for part in prefab.split('--- !u!')[1:]:
        kind,uid=part.split('\n')[0].split(' &')[:2]
        if kind=='1':names[uid]=re.search(r'm_Name: (.*)',part)[1]
        if kind=='4':
            parent=re.search(r'm_Father: \{fileID: (\d+)',part)[1]
            obj=re.search(r'm_GameObject: \{fileID: (\d+)',part)[1]
            nodes[uid]=parent,obj,{key:vector(re.search(r'm_Local'+key+r': (\{.*\})',part)[1]) for key in ['Position','Rotation','Scale']}
    n=int(re.search(r'm_VertexCount: (\d+)',mesh)[1])
    raw=bytes.fromhex(re.search(r'_typelessdata: (\w+)',mesh)[1])
    channels=[list(map(int,row)) for row in re.findall(r'- stream: (\d+)\s+offset: (\d+)\s+format: (\d+)\s+dimension: (\d+)',mesh)]
    stride=[0]*16
    for st,off,f,d in channels:
        if d:stride[st]=max(stride[st],off+d*[4,2,1,1,2,2,1,1,2,2,4,4][f])
    def array(i,typ):
        st,off,f,d=channels[i]
        return np.ndarray((n,d),typ,raw,sum((v*n+15)&~15 for v in stride[:st])+off,(stride[st],4))
    pos=np.column_stack((array(0,'<f4'),np.ones(n)))
    weight=array(12,'<f4');ids=array(13,'<u4')
    curves=tracks(clip)
    if not curves:return
    length=max(times[-1] for times,_ in curves.values())
    duration=max(.1,length/max(.1,speed))
    frames=[]
    for t in np.linspace(0,length,min(90,max(2,round(duration*20)))):
        cache={}
        def world(uid):
            if uid in cache:return cache[uid]
            parent,obj,local=nodes[uid]
            if parent=='0':return '',np.eye(4)
            path,base=world(parent)
            path=(path+'/'+names[obj]).lstrip('/')
            values=[]
            for k,v in local.items():
                if (path,k) in curves:
                    times,valuesByAxis=curves[path,k]
                    v=np.array([np.interp(t,times,a) for a in valuesByAxis])
                values.append(v)
            cache[uid]=path,base@matrix(*values)
            return cache[uid]
        matrices=np.array([world(b)[1] for b in bones])@bind
        verts=np.einsum('nk,nkij,nj->ni',weight,matrices[ids],pos)[:,:3]
        frames.append(verts)
    data=np.array(frames,dtype='>f4')
    if not np.isfinite(data).all():raise ValueError(guid)
    return struct.pack('>iif',n,len(frames),duration)+data.tobytes()
