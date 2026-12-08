import { readFileSync, readdirSync } from 'node:fs';
import { spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import path from 'node:path';
const root = fileURLToPath(new URL('../', import.meta.url));
function check(file, module = true) {
  const source = readFileSync(path.join(root, file), 'utf8');
  const result = spawnSync(process.execPath, module ? ['--input-type=module', '--check'] : ['--input-type=commonjs', '--check'], { input: source, encoding: 'utf8' });
  if (result.error) throw result.error;
  if (result.status !== 0) throw new Error(file + ': ' + result.stderr);
}
const files = readdirSync(path.join(root, 'js')).filter(file => file.endsWith('.js')).sort();
if (!files.includes('app.js')) throw new Error('app.js ausente');
for (const file of files) check('js/' + file);
check('sw.js', false);
const version = JSON.parse(readFileSync(path.join(root, 'version.json'), 'utf8')).version;
const html = readFileSync(path.join(root, 'index.html'), 'utf8');
if (typeof version !== 'string' || !/^\d+\.\d+\.\d+$/.test(version) || !html.includes('<title>Financeiro PRO ' + version + '</title>')) throw new Error('Versao web inconsistente');
console.log('Financeiro PRO Web ' + version + ' validado: ' + files.length + ' modulos e service worker.');
