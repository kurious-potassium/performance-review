#!/usr/bin/env python3
"""Compose acceptance test: app starts before Temporal, then recovers without another app restart."""
import os
import re
import subprocess
import sys
import time
from urllib.request import urlopen

def compose(*args):
    return subprocess.check_output(['docker', 'compose', *args], text=True, stderr=subprocess.STDOUT)

def query(sql):
    return compose('exec', '-T', 'postgres', 'psql', '-U', 'review', '-d', 'performance_review', '-Atc', sql).strip()

# This acceptance test temporarily changes running services and creates demo records.
# It checks initial unavailability, not just an outage after workers were already polling.
try:
    compose('stop', 'temporal')
    compose('restart', 'app')
    for attempt in range(40):
        try:
            with urlopen('http://localhost:8080/api/health', timeout=2) as response:
                if response.status == 200:
                    break
        except OSError:
            pass
        time.sleep(1)
    else:
        raise AssertionError('Application did not start without Temporal')
    result=subprocess.check_output([sys.executable, 'scripts/demo.py'], text=True, env={**os.environ,'DEMO_STAGE_DELAY':'0'})
    print(result, flush=True)
    assessment=re.search(r'Assessment: ([0-9a-f-]+)',result).group(1)
    assert int(query("SELECT count(*) FROM workflow_outbox WHERE delivered=false AND assessment_id='"+assessment+"'")) > 0
    print('Verified durable pending events while Temporal is unavailable.',flush=True)
finally:
    compose('start', 'temporal')

for attempt in range(90):
    delivered=int(query("SELECT count(*) FROM notifications WHERE delivered_at IS NOT NULL AND assessment_id='"+assessment+"'"))
    if delivered == 3:
        assert query("SELECT count(*) FROM workflow_outbox WHERE delivered=false AND assessment_id='"+assessment+"'") == '0'
        print('PASS: Temporal recovered without another app restart; all 3 completion emails delivered.',flush=True)
        break
    time.sleep(1)
else:
    raise AssertionError('Notification delivery did not recover within 90 seconds')
