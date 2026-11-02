import { readFileSync, mkdirSync, openSync } from 'node:fs';
import { spawn } from 'node:child_process';
import { fileURLToPath } from 'node:url';
const base = JSON.parse(readFileSync(new URL('../config/project.json', import.meta.url)));
const user = JSON.parse(readFileSync(new URL('../config/user.project.json', import.meta.url)));
const cls = { ...base.clsMcpServer, ...user.clsMcpServer };
mkdirSync(new URL('../var', import.meta.url), { recursive: true });
const log = openSync(new URL('../var/mcp.log', import.meta.url), 'a');
const child = spawn(process.execPath, [fileURLToPath(new URL('../node_modules/cls-mcp-server/dist/index.js', import.meta.url))], {
 env: { ...process.env, TENCENTCLOUD_SECRET_ID: cls.secretId, TENCENTCLOUD_SECRET_KEY: cls.secretKey, TRANSPORT: 'sse', PORT: String(cls.port), TZ: cls.timezone },
 stdio: ['ignore', log, log], detached: true
});
child.unref();
console.log(`CLS MCP pid=${child.pid}`);
