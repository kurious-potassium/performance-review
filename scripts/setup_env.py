#!/usr/bin/env python3
"""Generate local demo secrets without overwriting existing settings."""
import os
import secrets
from pathlib import Path
path=Path('.env')
if path.exists():
    raise SystemExit('.env already exists; preserved without changes.')
content='DATABASE_PASSWORD='+secrets.token_urlsafe(24)+'\nJWT_SECRET='+secrets.token_urlsafe(48)+'\nBOOTSTRAP_PASSWORD='+secrets.token_urlsafe(18)+'\n'
# O_EXCL protects against overwriting an existing file; mode 0600 restricts owner access.
fd=os.open(path,os.O_WRONLY|os.O_CREAT|os.O_EXCL,0o600)
with os.fdopen(fd,'w') as f:
    f.write(content)
print('Created .env with generated local demo secrets. Keep this file private.')
