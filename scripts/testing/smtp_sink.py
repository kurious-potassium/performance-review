#!/usr/bin/env python3
"""Local-only SMTP sink for integration checks; captures mail, never relays it."""
import asyncio
import os
from pathlib import Path

# Minimal SMTP protocol fixture for local integration; Compose normally uses Mailpit instead.
async def handle(reader, writer):
    writer.write(b'220 localhost test SMTP\r\n')
    data = False
    message = []
    while line := await reader.readline():
        if data:
            if line == b'.\r\n':
                with Path(os.environ.get('SMTP_CAPTURE', '/private/tmp/review-mail.eml')).open('ab') as out:
                    out.write(b'\n--- MESSAGE ---\n' + b''.join(message))
                data = False
                message = []
                writer.write(b'250 Accepted\r\n')
            else:
                message.append(line)
        elif line.upper().startswith((b'EHLO', b'HELO')):
            writer.write(b'250 localhost\r\n')
        elif line.upper().startswith(b'DATA'):
            data = True
            writer.write(b'354 End with dot\r\n')
        elif line.upper().startswith(b'QUIT'):
            writer.write(b'221 Bye\r\n')
            await writer.drain()
            break
        else:
            writer.write(b'250 OK\r\n')
        await writer.drain()
    writer.close()
    await writer.wait_closed()

async def main():
    server = await asyncio.start_server(handle, '127.0.0.1', int(os.environ.get('SMTP_PORT', '11025')))
    async with server:
        await server.serve_forever()

asyncio.run(main())
