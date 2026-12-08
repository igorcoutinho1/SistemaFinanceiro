import { cpSync, mkdirSync, rmSync, readFileSync, readdirSync, lstatSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import path from 'node:path';
const root = fileURLToPath(new URL('../', import.meta.url));
const out = path.join(root, 'public');
const files = ['index.html','success.html','manifest.json','version.json','sw.js'];
const dirs = {css: /\.css$/, js: /\.js$/, icons: /\.png$/};
rmSync(out, { recursive:true, force:true });
mkdirSync(out, { recursive:true });
function copy(relative) {
  const source = path.join(root, relative);
  if (!lstatSync(source).isFile()) throw new Error('Arquivo invalido: '+relative);
  cpSync(source,path.join(out,relative));
}
for (const file of files) copy(file);
for (const [dir,allowed] of Object.entries(dirs)) {
  mkdirSync(path.join(out,dir));
  for (const entry of readdirSync(path.join(root,dir),{withFileTypes:true})) {
    if (!entry.isFile() || !allowed.test(entry.name)) throw new Error('Recurso nao previsto: '+dir+'/'+entry.name);
    copy(dir+'/'+entry.name);
  }
}
for (const page of ['index.html','success.html']) {
  const html=readFileSync(path.join(out,page),'utf8');
  for (const match of html.matchAll(/(?:src|href)=["']([^"']+)["']/g)) {
    const url=match[1];
    if (!/^(?:\.?\/)?(?:js|css|icons)\//.test(url) && !/^(?:\.?\/)?(?:manifest\.json|index\.html|success\.html)$/.test(url)) continue;
    const rel=url.replace(/^\.?(\/)/,'').split(/[?#]/)[0];
    if (!lstatSync(path.join(out,rel)).isFile()) throw new Error('Recurso ausente: '+rel);
  }
}
console.log('Static output ready: public/index.html; public/version.json; CSS, JS, icons and PWA.');
