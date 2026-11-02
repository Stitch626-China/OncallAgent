import {readdirSync, readFileSync, writeFileSync, mkdirSync, existsSync, lstatSync, readlinkSync, rmSync} from 'node:fs';
import {resolve, relative, dirname, join, isAbsolute} from 'node:path';
import {fileURLToPath} from 'node:url';
const root = fileURLToPath(new URL('..', import.meta.url));
const docs = join(root, 'docs');
const mode = process.argv[2] ?? 'all';
function files(dir) {
  return existsSync(dir) ? readdirSync(dir, {withFileTypes: true}).flatMap(d => d.isDirectory() ? files(join(dir, d.name)) : [join(dir, d.name)]) : [];
}
function checkSymlink() {
  const link = join(docs, 'openspec');
  if (!existsSync(link) || !lstatSync(link).isSymbolicLink() || isAbsolute(readlinkSync(link)) || resolve(docs, readlinkSync(link)) !== join(root, 'openspec')) {
    throw new Error('docs/openspec须为指向../openspec的真实相对符号链接；Windows请启用Developer Mode、git config core.symlinks true并重新checkout。');
  }
}
function audit() {
  checkSymlink();
  let count = 0;
  for (const page of files(join(docs, 'changes')).filter(f => f.endsWith('.md'))) {
    for (const match of readFileSync(page, 'utf8').matchAll(/<!--@include:\s*(.+?)-->/g)) {
      const target = resolve(dirname(page), match[1].trim());
      if (!existsSync(target)) throw new Error(`include缺失 ${page}: ${target}`);
      count++;
    }
  }
  console.log(`include审计通过: ${count}个目标`);
}
if (mode === 'audit') { audit(); process.exit(0); }
if (!['active', 'archive', 'all'].includes(mode)) throw new Error('模式须为active/archive/all/audit');
checkSymlink();
const sidebar = [];
let index = '# 功能设计记录\n\n各功能的设计、实现定位与验证记录。\n\n';
for (const status of ['active', 'archive']) {
  const source = join(root, 'openspec/changes', status === 'archive' ? 'archive' : '');
  const pageRoot = join(docs, 'changes', status);
  const selected = mode === 'all' || mode === status;
  if (selected && existsSync(pageRoot)) {
    for (const entry of readdirSync(pageRoot)) if (!existsSync(join(source, entry))) rmSync(join(pageRoot, entry), {recursive: true, force: true});
  }
  const entries = existsSync(source) ? readdirSync(source, {withFileTypes: true}).filter(d => d.isDirectory() && d.name !== 'archive').sort((a,b) => a.name.localeCompare(b.name)) : [];
  const items = [];
  for (const entry of entries) {
    const change = join(source, entry.name);
    if (!existsSync(join(change, 'proposal.md'))) continue;
    const specs = files(join(change, 'specs')).filter(f => f.endsWith('spec.md'));
    const title = specs.map(spec => /^### Requirement: P\d+ (.+)$/m.exec(readFileSync(spec, 'utf8'))?.[1]).find(Boolean) ?? entry.name;
    if (status === 'archive') {
      if (!specs.length) throw new Error(`归档缺delta specs ${entry.name}`);
      for (const spec of specs) {
        const capability = relative(join(change, 'specs'), spec).split(/[\\/]/)[0];
        const main = join(root, 'openspec/specs', capability, 'spec.md');
        if (!existsSync(main)) throw new Error(`主规格未同步 ${capability}`);
        for (const requirement of readFileSync(spec, 'utf8').split(/(?=### Requirement: )/).slice(1)) {
          if (!readFileSync(main, 'utf8').includes(requirement.trim())) throw new Error(`主规格需求正文未同步 ${capability}`);
        }
      }
    }
    const page = join(pageRoot, entry.name, 'index.md');
    if (selected) {
      mkdirSync(dirname(page), {recursive: true});
      const archivedDate = /^\d{4}-\d{2}-\d{2}/.exec(entry.name)?.[0];
      const metadataPath = join(change, '.openspec.yaml');
      const createdDate = existsSync(metadataPath) ? /^created:\s*(\d{4}-\d{2}-\d{2})/m.exec(readFileSync(metadataPath,'utf8'))?.[1] : undefined;
      if (!createdDate) throw new Error(`变更缺少created元数据 ${entry.name}`);
      let text = `---\ntitle: ${JSON.stringify(title)}\nstatus: ${status}\ncreatedDate: ${createdDate}\n${status === 'archive' ? `archivedDate: ${archivedDate}\n` : ''}---\n\n# ${title}\n\n`;
      const artifactEntries = [['功能概述','proposal.md'], ['设计','design.md'], ['实现检查','tasks.md']];
      for (const spec of specs) artifactEntries.push([`规格 ${relative(join(change,'specs'),spec).split(/[\\/]/)[0]}`, relative(change, spec)]);
      for (const [label, file] of artifactEntries) if (existsSync(join(change, file))) {
        const target = join(docs, 'openspec/changes', status === 'archive' ? 'archive' : '', entry.name, file);
        text += `## ${label}\n\n<!--@include: ${relative(dirname(page),target).replaceAll('\\','/')}-->\n\n`;
      }
      writeFileSync(page, text.trimEnd() + '\n');
    }
    if (!existsSync(page)) continue;
    const link = `/changes/${status}/${entry.name}/`;
    items.push({text: title, link});
    index += `- [${title}](${link})\n`;
  }
  sidebar.push({text: status === 'active' ? '设计草案' : '设计记录', items});
}
writeFileSync(join(docs, 'changes/index.md'), index);
writeFileSync(join(docs, '.vitepress/wiki-sidebar.json'), JSON.stringify(sidebar, null, 2));
audit();
console.log(`WIKI ${mode} 已同步`);
