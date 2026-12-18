import {readdirSync, readFileSync, writeFileSync, mkdirSync, existsSync, rmSync} from 'node:fs';
import {resolve, relative, dirname, join} from 'node:path';
import {fileURLToPath} from 'node:url';
const root = fileURLToPath(new URL('..', import.meta.url));
const docs = join(root, 'docs');
const mode = process.argv[2] ?? 'all';
// 统一换行，避免主规格（CRLF）与归档 delta 规格（LF）逐字比较失败
const lf = text => text.replaceAll('\r\n', '\n');
function files(dir) {
  return existsSync(dir) ? readdirSync(dir, {withFileTypes: true}).flatMap(d => d.isDirectory() ? files(join(dir, d.name)) : [join(dir, d.name)]) : [];
}
// 校验生成页面中的 include 均指向仓库内真实文件；不再依赖 docs/openspec 符号链接
function audit() {
  let count = 0;
  for (const page of files(join(docs, 'changes')).filter(f => f.endsWith('.md'))) {
    for (const match of readFileSync(page, 'utf8').matchAll(/<!--@include:\s*(.+?)-->/g)) {
      const target = resolve(dirname(page), match[1].trim());
      if (!existsSync(target)) throw new Error(`include缺失 ${page}: ${target}`);
      if (!target.startsWith(root)) throw new Error(`include越界 ${page}: ${target}`);
      count++;
    }
  }
  console.log(`include审计通过: ${count}个目标`);
}
if (mode === 'audit') { audit(); process.exit(0); }
if (!['active', 'archive', 'all'].includes(mode)) throw new Error('模式须为active/archive/all/audit');
const sidebar = [];
let index = '# 功能设计记录\n\n各功能的设计、实现定位与验证记录。\n\n';
// 同一需求可能被后续归档变更 MODIFIED，仅最新归档的正文必须与主规格一致
const archiveRoot = join(root, 'openspec/changes/archive');
const latestRequirement = new Map();
if (existsSync(archiveRoot)) {
  for (const name of readdirSync(archiveRoot, {withFileTypes: true}).filter(d => d.isDirectory()).map(d => d.name).sort()) {
    const change = join(archiveRoot, name);
    for (const spec of files(join(change, 'specs')).filter(f => f.endsWith('spec.md'))) {
      const capability = relative(join(change, 'specs'), spec).split(/[\\/]/)[0];
      for (const requirement of lf(readFileSync(spec, 'utf8')).split(/(?=### Requirement: )/).slice(1)) {
        const header = /^### Requirement: (.+)$/m.exec(requirement)?.[1]?.trim();
        if (header) latestRequirement.set(`${capability}|${header}`, {entry: name, text: requirement.trim()});
      }
    }
  }
}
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
    // 命名回归防护：活跃变更须字母开头（避免日期前缀导致 OpenSpec CLI 报 Invalid change name），
    // 归档目录须为单日期前缀 + 英文名（避免重复日期前缀或手工改名漂移）。
    if (status === 'active' && !/^[A-Za-z][A-Za-z0-9-]*$/.test(entry.name))
      throw new Error(`活跃变更名须以字母开头且仅含字母/数字/连字符: ${entry.name}`);
    if (status === 'archive' && !/^\d{4}-\d{2}-\d{2}-[A-Za-z][A-Za-z0-9-]*$/.test(entry.name))
      throw new Error(`归档目录须为 YYYY-MM-DD-英文名: ${entry.name}`);
    const change = join(source, entry.name);
    if (!existsSync(join(change, 'proposal.md'))) continue;
    const specs = files(join(change, 'specs')).filter(f => f.endsWith('spec.md'));
    const metadataPath = join(change, '.openspec.yaml');
    const metadata = existsSync(metadataPath) ? readFileSync(metadataPath, 'utf8') : '';
    // 变更可用 .openspec.yaml 的 title 覆盖默认标题，避免多能力页面以偏概全
    const title = /^title:\s*(.+)$/m.exec(metadata)?.[1]?.trim()
      || specs.map(spec => /^### Requirement: P\d+ (.+)$/m.exec(readFileSync(spec, 'utf8'))?.[1]).find(Boolean)
      || entry.name;
    if (status === 'archive') {
      if (!specs.length) throw new Error(`归档缺delta specs ${entry.name}`);
      for (const spec of specs) {
        const capability = relative(join(change, 'specs'), spec).split(/[\\/]/)[0];
        const main = join(root, 'openspec/specs', capability, 'spec.md');
        if (!existsSync(main)) throw new Error(`主规格未同步 ${capability}`);
        const mainText = lf(readFileSync(main, 'utf8'));
        for (const requirement of lf(readFileSync(spec, 'utf8')).split(/(?=### Requirement: )/).slice(1)) {
          const header = /^### Requirement: (.+)$/m.exec(requirement)?.[1]?.trim();
          if (!header || !mainText.includes(`### Requirement: ${header}`))
            throw new Error(`主规格缺少需求 ${capability}: ${header}`);
          const latest = latestRequirement.get(`${capability}|${header}`);
          if (latest?.entry === entry.name && !mainText.includes(requirement.trim()))
            throw new Error(`主规格需求正文未同步 ${capability}`);
        }
      }
    }
    const page = join(pageRoot, entry.name, 'index.md');
    if (selected) {
      mkdirSync(dirname(page), {recursive: true});
      const archivedDate = /^\d{4}-\d{2}-\d{2}/.exec(entry.name)?.[0];
      const createdDate = /^created:\s*(\d{4}-\d{2}-\d{2})/m.exec(metadata)?.[1];
      if (!createdDate) throw new Error(`变更缺少created元数据 ${entry.name}`);
      let text = `---\ntitle: ${JSON.stringify(title)}\nstatus: ${status}\ncreatedDate: ${createdDate}\n${status === 'archive' ? `archivedDate: ${archivedDate}\n` : ''}---\n\n# ${title}\n\n`;
      const artifactEntries = [['功能概述','proposal.md'], ['设计','design.md'], ['实现检查','tasks.md']];
      for (const spec of specs) artifactEntries.push([`规格 ${relative(join(change,'specs'),spec).split(/[\\/]/)[0]}`, relative(change, spec)]);
      for (const [label, file] of artifactEntries) if (existsSync(join(change, file))) {
        // 直接从仓库根 openspec 读取正文，页面相对路径因此上溯 4 级
        const target = join(change, file);
        text += `## ${label}\n\n<!--@include: ${relative(dirname(page), target).replaceAll('\\','/')}-->\n\n`;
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
