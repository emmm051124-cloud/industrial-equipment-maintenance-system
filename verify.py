"""Run against a seeded development database. Adds one completed demonstration order."""
import requests,uuid,os
api='http://127.0.0.1:'+os.getenv('FORGE_TEST_PORT','18100')+'/api/'
calls=0
def call(path,t='',body=None,status=200,method=None):
 global calls
 r=requests.request(method or ('POST' if body!=None else 'GET'),api+path,json=body,headers={'Authorization':'Bearer '+t},timeout=10)
 assert r.status_code==status,(path,r.status_code)
 assert set(r.json())=={'code','message','data'} and r.json()['code']==status
 if path=='login' and status==401:assert r.json()['message']=='用户名或密码错误'
 assert '"password"' not in r.text
 calls+=1
 return r.json()['data']
def login(n):
 return call('login',body=dict(name=n,password='Forge2026'))['token']
def put(p,t,d,status=200):return call(p,t,d,status,'PUT')
def delete(p,t,status=200):return call(p,t,None,status,'DELETE')
call('me',status=401)
for weak in ['abcdef','a1234','123456']:
 call('register',body=dict(name='weak'+uuid.uuid4().hex[:6],password=weak),status=400)
bad=dict(name='operator',password='123456')
call('register',body=bad,status=400)
call('login',body=bad,status=401)
call('login',body=dict(name='missing',password='bad'),status=401)
a,o,t,c,l=map(login,['admin','operator','tech','chief','lin'])
call('users',o,status=403)
call('export',o,status=403)
call('assets',o,dict(name='test'),403)
print('PASS 401 / 403 / weak password')
n='test'+uuid.uuid4().hex[:9]
user=dict(name=n,password='Forge2026')
uid=call('register',body=user)
call('register',body=user,status=409)
x=login(n)
assert call('me',x)['roles']==['设备操作员']
assert 'role:manage' not in call('me',x)['permissions']
second=call('users',a,dict(name=n+'b',password='Forge2026',enabled=1,ids=[2]))
assert call('users?id='+str(second),a)['rows'][0]['name']==n+'b'
delete('users/'+str(second),a)
role=dict(name=n,ids=[17])
rid=call('roles',a,role)
u=dict(name=n,enabled=1,ids=[2,rid])
put('users/'+str(uid),a,u)
assert len(call('me',x)['roles'])==2
assert call('roles?id='+str(rid),a)['rows'][0]['name']==n
call('export',x)
put('roles/'+str(rid),a,dict(name=n,ids=[]))
call('export',x,status=403)
put('users/'+str(uid),a,dict(u,enabled=0))
call('me',x,status=401)
put('users/'+str(uid),a,u)
call('me',login(n))
delete('users/'+str(uid),a);delete('roles/'+str(rid),a)
print('PASS register / multiple roles / revoke / disable / cleanup')
asset=dict(name=n,location='A01',category=1)
eid=call('assets',c,asset)
put('assets/'+str(eid),c,dict(asset,location='B01'))
assert call('assets?q='+n,c)['rows'][0]['location']=='B01'
d=dict(equipment=eid,detail='测试')
tmp='orders/'+str(call('orders',o,d))
put(tmp,l,d,403);delete(tmp,l,403);call(tmp,l,status=403)
put(tmp,o,dict(d,detail='测试修改'))
delete(tmp,o);delete('assets/'+str(eid),c)
print('PASS device CRUD / own order CRUD / ID ownership')
call('orders',o,dict(equipment=1,detail=''),400)
p='orders/'+str(call('orders',o,dict(equipment=1,detail='主轴升温，检查冷却回路')))
call(p+'/finish',t,{},409)
assert 1 not in [r['id'] for r in call('options/engineers',c)]
call(p+'/assign',c,dict(engineer=1),400)
call(p+'/assign',c,dict(engineer=3))
call(p+'/accept',a,{},403)
call(p+'/accept',t,{})
call(p+'/accept',t,{},409)
call(p+'/finish',t,dict(note='疏通冷却管路'))
call(p+'/reject',c,dict(note='需追加负载试验'))
call(p+'/finish',t,dict(note='负载试验温度正常'))
call(p+'/inspect',c,dict(note='验收通过'))
call(p+'/rate',o,dict(note='5 星，设备恢复正常'))
assert call(p,o)['status']=='已完成'
print('PASS dispatch / accept / repair / reject / repair / inspect / rate',p)
assert len(call('orders?size=2&page=2',a)['rows'])==2
assert call('orders?late=true',a)['total']==call('board',a)['late']
assert call('logs?q=GD'+p.split('/')[-1],a)['total']>=8
call('logs',o,status=403)
call('orders?size=0',o,status=400)
call('orders',o,dict(equipment=1,detail='   '),400)
print('PASS response envelope / admin CRUD / logs / invalid input')
call('logout',o,{})
call('me',o,status=401)
print('PASS pagination / overdue / logout old token 401')
print('HTTP checks:',calls)
