import { spawnSync } from 'node:child_process'
import { fileURLToPath } from 'node:url'

const backend = fileURLToPath(new URL('../backend/', import.meta.url))
const windows = process.platform === 'win32'
const mavenArgs = ['-Dspring-boot.run.profiles=local', 'spring-boot:run']
const command = windows ? 'cmd.exe' : 'sh'
const args = windows ? ['/d', '/s', '/c', 'mvnw.cmd', ...mavenArgs] : ['./mvnw', ...mavenArgs]
const result = spawnSync(command, args, { cwd: backend, stdio: 'inherit' })

if (result.error) console.error(result.error.message)
process.exitCode = result.status ?? 1
