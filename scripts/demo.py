#!/usr/bin/env python3
"""Repeatable HTTP integration/demo scenario. Python standard library only."""
import concurrent.futures
import json
import os
import sys
import time
import uuid
from datetime import date, timedelta
from urllib.request import Request, urlopen
from urllib.error import HTTPError

BASE = os.environ.get('API_URL', 'http://localhost:8080').rstrip('/')
PASSWORD = os.environ.get('BOOTSTRAP_PASSWORD')
if not PASSWORD:
    sys.exit('Set BOOTSTRAP_PASSWORD to the password used to seed the demo accounts.')
checks = 0

# Shared HTTP assertion helper. A successful run includes expected failures (400/401/403/409).
def request(method, path, body=None, token=None, expected=200, key=None):
    global checks
    headers = {'Content-Type': 'application/json'}
    if token:
        headers['Authorization'] = 'Bearer ' + token
    if key:
        headers['Idempotency-Key'] = key
    req = Request(BASE + path, data=json.dumps(body).encode() if body is not None else None, headers=headers, method=method)
    try:
        with urlopen(req, timeout=20) as response:
            code, data = response.status, response.read()
    except HTTPError as error:
        code, data = error.code, error.read()
    assert code == expected, f'{method} {path}: expected {expected}, got {code}: {data.decode()}'
    checks += 1
    return json.loads(data) if data else None

def login(name):
    return request('POST', '/api/auth/login', {'email': name + '@example.test', 'password': PASSWORD})['accessToken']

request('GET', '/api/health')
request('GET', '/api/assessments', expected=401)
request('POST', '/api/auth/login', {'email': 'employee@example.test', 'password': 'incorrect-password'}, expected=401)
admin, employee, manager, senior, other = [login(n) for n in ['admin', 'employee', 'manager', 'senior', 'other']]
request('GET', '/api/employees', token=employee, expected=403)
request('GET', '/api/employees', token=admin)
request('POST', '/api/cycles', {'name': 'Invalid', 'startsOn': str(date.today()), 'endsOn': str(date.today()-timedelta(days=1))}, admin, 400)
cycle = request('POST', '/api/cycles', {'name': 'Demo-' + str(uuid.uuid4())[:8], 'startsOn': str(date.today()-timedelta(days=1)), 'endsOn': str(date.today()+timedelta(days=30))}, admin, 201)
a = request('POST', '/api/assessments', {'cycleId': cycle['id']}, employee, 201)
assert request('POST', '/api/assessments', {'cycleId': cycle['id']}, employee, 201)['id'] == a['id']
path = '/api/assessments/' + a['id']
request('GET', path, token=other, expected=403)
request('GET', path+'/audit', token=other, expected=403)
request('POST', path+'/commands', {'action':'SAVE_DRAFT','summary':'Missing version','goals':[]},employee,400,str(uuid.uuid4()))
request('POST', path+'/commands', {'action':'SAVE_DRAFT','version':a['version'],'summary':'Null goal','goals':[None]},employee,400,str(uuid.uuid4()))
request('POST', path+'/commands', {'action':'SUBMIT','version':a['version']}, employee,400,str(uuid.uuid4()))
request('POST', path+'/commands', {'action':'SAVE_DRAFT','version':a['version'],'summary':'Summary','goals':[{'title':'Bad','description':'Invalid','progress':101}]},employee,400,str(uuid.uuid4()))

# Each successful mutation uses the version returned by the preceding response.
# New actions get new idempotency keys; the dedicated retry checks reuse a key.
def command(actor, action, **fields):
    global a
    body = {'action': action, 'version': a['version'], **fields}
    a = request('POST', path+'/commands', body, actor, key=str(uuid.uuid4()))
    print(action, '->', a['status'], 'version', a['version'], flush=True)
    time.sleep(float(os.environ.get('DEMO_STAGE_DELAY', '0')))
    return a

body={'action':'SAVE_DRAFT','version':a['version'],'summary':'Delivered APIs and improved reliability.','goals':[{'title':'API reliability','description':'Reduce errors and automate tests','progress':80}]}
key=str(uuid.uuid4())
a=request('POST',path+'/commands',body,employee,key=key)
assert request('POST',path+'/commands',body,employee,key=key)==a, 'Idempotent retry changed response'
request('POST',path+'/commands',{**body,'summary':'Different'},employee,409,key)
request('POST',path+'/commands',body,employee,409,str(uuid.uuid4()))
# Two writers using the same version: exactly one commits.
body={**body,'version':a['version']}
def concurrent_save(_):
    req=Request(BASE+path+'/commands',data=json.dumps(body).encode(),headers={'Content-Type':'application/json','Authorization':'Bearer '+employee,'Idempotency-Key':str(uuid.uuid4())},method='POST')
    try:
        with urlopen(req,timeout=20) as response: return response.status
    except HTTPError as error: return error.code
with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
    assert sorted(pool.map(concurrent_save,range(2)))==[200,409], 'Optimistic concurrency failed'
a=request('GET',path,token=employee)
command(employee,'SUBMIT')
request('POST',path+'/commands',{'action':'SAVE_DRAFT','version':a['version'],'summary':'Locked','goals':[]},employee,409,str(uuid.uuid4()))
request('POST',path+'/commands',{'action':'SUBMIT_MANAGER','version':a['version'],'feedback':'Not assigned','rating':5},other,403,str(uuid.uuid4()))
command(manager,'SAVE_MANAGER',feedback='Please quantify the outcomes',rating=3)
command(manager,'RETURN',feedback='Add measurable results')
command(employee,'SAVE_DRAFT',summary='Delivered 12 APIs; reduced error rate by 30%.',goals=[{'title':'API reliability','description':'Error rate reduced by 30%','progress':100}])
command(employee,'SUBMIT')
command(manager,'SUBMIT_MANAGER',feedback='Verified outcomes. Strong delivery.',rating=4)
request('POST',path+'/commands',{'action':'SAVE_MANAGER','version':a['version'],'feedback':'Locked','rating':2},manager,409,str(uuid.uuid4()))
command(senior,'SAVE_SENIOR',feedback='Reviewing final evidence',rating=4)
command(senior,'COMPLETE',feedback='Approved. Continue the reliability initiative.',rating=5)
request('POST',path+'/commands',{'action':'COMPLETE','version':a['version'],'feedback':'Locked','rating':1},senior,409,str(uuid.uuid4()))
audit=request('GET',path+'/audit',token=employee)
assert len(audit)==a['version']+1, 'Audit history is incomplete'
assert audit[-1]['toStatus']=='COMPLETED'
assert any(row['id']==a['id'] for row in request('GET','/api/assessments',token=manager))
spec=request('GET','/v3/api-docs')
assert '/api/assessments/{id}/commands' in spec['paths']
print(f'PASS: {checks} HTTP checks plus concurrent-write and audit assertions.')
print('Assessment:',a['id'])
print('Audit entries:',len(audit))
print('Swagger:',BASE+'/swagger-ui.html')
