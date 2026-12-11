import { spawnSync } from 'node:child_process'
import { fileURLToPath } from 'node:url'

const workspace = fileURLToPath(new URL('../', import.meta.url))
const result = spawnSync('docker', ['compose', '-f', 'compose.dev-db.yaml', 'up', '--build', '-d', '--wait', 'backend'], {
  cwd: workspace,
  stdio: 'inherit',
})

if (result.error) console.error(result.error.message)
if (result.status === 0) console.log('Backend ready at http://127.0.0.1:8080/api/v1/health')
process.exitCode = result.status ?? 1
