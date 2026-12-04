#!/usr/bin/env node
/**
 * ai-context bundle builder. Packs a git repo with Repomix into `<repo>-<bundle>.txt` snapshots.
 *
 * The SAME file runs in CI (copied into each repo as .github/ai-context/bundle.mjs) and locally
 * (scripts/sync-snapshot.sh and scripts/onboard-repo.sh run the kit's own copy in lib/).
 * Keep it dependency-free: Node >= 20 standard library plus `npx repomix`.
 *
 * Usage:
 *   node bundle.mjs --repo-dir <dir> --out <dir> --source ci|local [--wip] [--only a,b] [--suggest]
 *
 *   --wip      build only <repo>-wip.txt from the "wip" section of .ai-context.json
 *   --only     build only these bundle names
 *   --suggest  pack the whole repo once, print token counts per folder and a proposed bundle list
 *
 * Reads <repo>/.ai-context.json (see templates/ai-context.json). Writes the snapshots plus
 * <out>/summary.json: {repo, header, bundles:[{name,file,bytes,tokens,files,compress}], uncovered:[]}
 *
 * Every snapshot starts with one header line (handoff-protocol.md):
 *   Repository: X | Branch: B | Commit: <12 hex> | Commit time: <UTC> | Generated: <UTC> | Source: ci|local | Bundle: <name>
 *
 * Exit codes: 0 ok, 1 usage/config error, 2 Repomix flagged possible secrets, 3 Repomix failed.
 */

import { spawnSync } from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

/** Always excluded, whatever a repo's config says (secrets and signing material). */
export const ALWAYS_IGNORE = [
  '**/.env', '**/.env.*', '**/*.jks', '**/*.keystore', '**/google-services.json', '**/local.properties',
];

/** Defaults for keys a repo's .ai-context.json may omit. */
export const DEFAULTS = {
  repomixVersion: '1.19.0',
  repomixConfig: 'repomix.config.json',
  tokenWarn: 200000,
  baseBranch: 'main',
  bundles: [
    { name: 'full', compress: false, include: '', ignore: '' },
    { name: 'map', compress: true, include: '', ignore: '' },
  ],
  wip: { compress: false, include: '', ignore: '', changedOnly: false },
};

// ---------- small helpers (exported for tests) ----------

/** Parse argv into {flags}. Boolean flags have no value. */
export function parseArgs(argv) {
  const out = {};
  const bool = new Set(['wip', 'suggest']);
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (!a.startsWith('--')) throw new Error(`unexpected argument: ${a}`);
    const key = a.slice(2);
    if (bool.has(key)) out[key] = true;
    else {
      if (i + 1 >= argv.length) throw new Error(`missing value for ${a}`);
      out[key] = argv[++i];
    }
  }
  return out;
}

/** Make a repo label safe for a Drive file name ([A-Za-z0-9._-]). */
export function safeLabel(s) {
  const v = String(s).replace(/[^A-Za-z0-9._-]+/g, '-').replace(/^[-.]+|[-.]+$/g, '');
  if (!v) throw new Error(`cannot make a file label from "${s}"`);
  return v;
}

/** Load and validate .ai-context.json merged over DEFAULTS. Throws with a clear message. */
export function loadConfig(repoDir, fallbackText = null) {
  const p = path.join(repoDir, '.ai-context.json');
  let raw = {};
  const text = fs.existsSync(p) ? fs.readFileSync(p, 'utf8') : fallbackText;
  if (text) {
    try { raw = JSON.parse(text); }
    catch (e) { throw new Error(`.ai-context.json is not valid JSON: ${e.message}`); }
  }
  const cfg = { ...DEFAULTS, ...raw, wip: { ...DEFAULTS.wip, ...(raw.wip || {}) } };
  if (!Array.isArray(cfg.bundles) || cfg.bundles.length === 0) throw new Error('.ai-context.json: "bundles" must be a non-empty list');
  const seen = new Set();
  cfg.bundles = cfg.bundles.map((b) => {
    if (!b || typeof b.name !== 'string' || !/^[a-z0-9][a-z0-9-]*$/.test(b.name)) {
      throw new Error(`.ai-context.json: bundle name "${b && b.name}" must match [a-z0-9-]`);
    }
    if (b.name === 'wip') throw new Error('.ai-context.json: "wip" is reserved for the local snapshot');
    if (seen.has(b.name)) throw new Error(`.ai-context.json: duplicate bundle "${b.name}"`);
    seen.add(b.name);
    return { compress: false, include: '', ignore: '', ...b };
  });
  for (const b of [...cfg.bundles, cfg.wip]) {
    const extra = [].concat(b.extraArgs || []);
    if (extra.some((x) => /no-security-check/.test(x))) throw new Error('.ai-context.json: the Repomix security check may not be turned off');
  }
  return cfg;
}

/** Build the one-line snapshot header. `extra` adds trailing "Key: value" fields. */
export function buildHeader({ repo, branch, commit, commitTime, generated, source, bundle, extra = {} }) {
  const fields = [
    ['Repository', repo], ['Branch', branch], ['Commit', commit], ['Commit time', commitTime],
    ['Generated', generated], ['Source', source], ['Bundle', bundle], ...Object.entries(extra),
  ];
  return fields.map(([k, v]) => `${k}: ${v}`).join(' | ');
}

/** UTC time as YYYY-MM-DDTHH:MMZ. */
export function utcMinute(date) {
  return new Date(date).toISOString().slice(0, 16) + 'Z';
}

/** Pull numbers and flagged files out of Repomix's console summary (run with NO_COLOR). */
export function parseRepomixLog(log) {
  const clean = log.replace(/\x1b\[[0-9;?]*[A-Za-z]/g, '');
  const tok = clean.match(/Total Tokens:\s*([\d,]+)/);
  const sus = clean.match(/(\d+) suspicious file\(s\) detected/);
  const flagged = [];
  if (sus) {
    const section = clean.split(/detected and excluded from the output:/)[1] || '';
    for (const line of section.split(/\r?\n/)) {
      const m = line.match(/^\s*\d+\.\s+(.+?)\s*$/);
      if (m) flagged.push(m[1]);
      if (/These files have been excluded/.test(line)) break;
    }
  }
  return { tokens: tok ? Number(tok[1].replace(/,/g, '')) : null, suspicious: sus ? Number(sus[1]) : 0, flagged };
}

/** List the file paths packed into a Repomix XML output, in order. */
export function filesInOutput(xml) {
  return [...xml.matchAll(/<file path="([^"]+)">/g)].map((m) => m[1]);
}

/** Map each packed file to its content length in chars (used by --suggest). */
export function fileSizes(xml) {
  const sizes = new Map();
  for (const m of xml.matchAll(/<file path="([^"]+)">\n([\s\S]*?)\n<\/file>/g)) sizes.set(m[1], m[2].length);
  return sizes;
}

/**
 * Files that are eligible but in no uncompressed bundle. Eligible = `inventory` when given (every
 * file Repomix would pack with no include filter), else the union of bundles without an include
 * filter. Empty when the check doesn't apply (no eligible set, or no uncompressed bundle).
 */
export function uncoveredFiles(results, inventory = null) {
  const eligible = new Set(inventory || []);
  if (!inventory) for (const r of results) if (!r.include) r.files.forEach((f) => eligible.add(f));
  const full = results.filter((r) => !r.compress);
  if (eligible.size === 0 || full.length === 0) return [];
  const covered = new Set(full.flatMap((r) => r.files));
  return [...eligible].filter((f) => !covered.has(f)).sort();
}

/**
 * Propose bundles from per-file sizes. Under the budget: full + map. Otherwise: map plus one
 * uncompressed bundle per folder, splitting a folder into its subfolders while it is too big,
 * and packing small folders together. Token counts are estimated as chars / 4.
 */
export function suggestBundles(sizes, budget) {
  const est = (chars) => Math.ceil(chars / 4);
  const total = est([...sizes.values()].reduce((a, b) => a + b, 0));
  if (total <= budget) {
    return { total, bundles: DEFAULTS.bundles.map((b) => ({ ...b, estTokens: b.compress ? null : total })) };
  }
  // Group by path prefix, deepening any group over budget (max depth 4).
  const group = (files, depth) => {
    const g = new Map();
    for (const f of files) {
      const parts = f.split('/');
      const key = parts.length > depth ? parts.slice(0, depth).join('/') : '(root files)';
      if (!g.has(key)) g.set(key, []);
      g.get(key).push(f);
    }
    return g;
  };
  const leaves = [];
  const walk = (files, depth, prefix) => {
    for (const [key, fs_] of group(files, depth)) {
      const tokens = est(fs_.reduce((a, f) => a + sizes.get(f), 0));
      if (tokens > budget && depth < 4 && key !== '(root files)') walk(fs_, depth + 1, key);
      else leaves.push({ key: key === '(root files)' ? (prefix ? `${prefix}/*` : '*') : key, tokens, files: fs_ });
    }
  };
  walk([...sizes.keys()], 1, '');
  // First-fit pack the leaves (largest first) into bundles under the budget.
  leaves.sort((a, b) => b.tokens - a.tokens);
  const packs = [];
  for (const leaf of leaves) {
    const fit = packs.find((p) => p.tokens + leaf.tokens <= budget);
    if (fit) { fit.keys.push(leaf.key); fit.tokens += leaf.tokens; } else packs.push({ keys: [leaf.key], tokens: leaf.tokens });
  }
  const pattern = (k) => (k === '*' ? '*' : k.endsWith('/*') ? k : `${k}/**`);
  const bundles = [{ name: 'map', compress: true, include: '', ignore: '', estTokens: null }];
  packs.forEach((p, i) => {
    const first = p.keys[0].replace(/\/\*$/, '').replace(/[^A-Za-z0-9]+/g, '-').toLowerCase().replace(/^-|-$/g, '') || 'root';
    const name = packs.length === 1 ? 'full' : `${first.split('-').slice(-2).join('-')}${packs.filter((q) => q.keys[0] === p.keys[0]).length > 1 ? `-${i}` : ''}`;
    bundles.push({ name: uniqueName(name, bundles), compress: false, include: p.keys.map(pattern).join(','), ignore: '', estTokens: p.tokens });
  });
  return { total, bundles };
}

function uniqueName(name, bundles) {
  let n = name.slice(0, 40) || 'part';
  let i = 2;
  while (bundles.some((b) => b.name === n) || n === 'wip') n = `${name}-${i++}`;
  return n;
}

// ---------- git and repomix ----------

function git(repoDir, args, opts = {}) {
  const r = spawnSync('git', args, { cwd: repoDir, encoding: 'utf8', ...opts });
  if (r.status !== 0) throw new Error(`git ${args.join(' ')} failed: ${(r.stderr || '').trim()}`);
  return r.stdout.trim();
}

/** Repo name from the origin remote URL (".../ironlog.git" -> "ironlog"), or null. Worktree folders have other names. */
function originName(repoDir) {
  try { return git(repoDir, ['remote', 'get-url', 'origin']).replace(/\.git$/, '').split(/[/:]/).pop() || null; } catch { return null; }
}

function gitInfo(repoDir) {
  const commit = git(repoDir, ['rev-parse', 'HEAD']);
  let branch = process.env.GITHUB_REF_NAME || git(repoDir, ['rev-parse', '--abbrev-ref', 'HEAD']);
  if (branch === 'HEAD') branch = 'detached';
  const commitTime = utcMinute(git(repoDir, ['log', '-1', '--format=%cI']));
  const dirty = git(repoDir, ['status', '--porcelain']) !== '';
  return { commit, branch, commitTime, dirty };
}

/** Files changed on this branch vs the merge base with the base branch, plus uncommitted and untracked ones. */
function changedFiles(repoDir, baseBranch) {
  let base = null;
  for (const ref of [`origin/${baseBranch}`, baseBranch]) {
    try { base = git(repoDir, ['merge-base', 'HEAD', ref]); break; } catch { /* try next */ }
  }
  if (!base) return null;
  const names = new Set([
    ...git(repoDir, ['diff', '--name-only', base]).split('\n'),
    ...git(repoDir, ['ls-files', '--others', '--exclude-standard']).split('\n'),
  ].filter(Boolean));
  const existing = [...names].filter((f) => fs.existsSync(path.join(repoDir, f))).sort();
  const deleted = [...names].filter((f) => !fs.existsSync(path.join(repoDir, f))).sort();
  return { base, existing, deleted };
}

/** Run Repomix once. Returns {xml, log}. Throws with exit code 3 on failure. */
function runRepomix(repoDir, cfg, spec, outFile, stdinFiles) {
  const args = [`repomix@${cfg.repomixVersion}`, '--style', 'xml', '-o', outFile];
  const confPath = cfg.repomixConfigPath || path.join(repoDir, cfg.repomixConfig);
  if (fs.existsSync(confPath)) args.push('--config', confPath);
  if (spec.compress) args.push('--compress');
  if (spec.include && !stdinFiles) args.push('--include', spec.include);
  args.push('--ignore', [...ALWAYS_IGNORE, ...String(spec.ignore || '').split(',').map((s) => s.trim()).filter(Boolean)].join(','));
  if (stdinFiles) args.push('--stdin');
  args.push(...[].concat(spec.extraArgs || []));
  const env = { ...process.env, NO_COLOR: '1', FORCE_COLOR: '0' };
  // On Windows npx is a .cmd shim that needs a shell; run npm's npx-cli.js with node instead.
  const npxCli = path.join(path.dirname(process.execPath), 'node_modules', 'npm', 'bin', 'npx-cli.js');
  // AI_CONTEXT_REPOMIX=<script.mjs> swaps in a stand-in (offline tests use tests/fake-repomix.mjs).
  const fake = process.env.AI_CONTEXT_REPOMIX;
  const [cmd, finalArgs] = fake
    ? [process.execPath, [fake, ...args.slice(1)]]
    : process.platform === 'win32' && fs.existsSync(npxCli)
      ? [process.execPath, [npxCli, '-y', ...args]]
      : ['npx', ['-y', ...args]];
  const r = spawnSync(cmd, finalArgs, {
    cwd: repoDir, env, encoding: 'utf8', maxBuffer: 64 * 1024 * 1024, windowsHide: true,
    input: stdinFiles ? stdinFiles.join('\n') + '\n' : undefined,
  });
  const log = `${r.stdout || ''}\n${r.stderr || ''}`;
  if (r.status !== 0 || !fs.existsSync(outFile)) {
    const err = new Error(`Repomix failed (exit ${r.status}):\n${log.trim().split('\n').slice(-15).join('\n')}`);
    err.exitCode = 3;
    throw err;
  }
  return { xml: fs.readFileSync(outFile, 'utf8'), log };
}

// ---------- main ----------

function packOne({ repoDir, outDir, cfg, label, name, spec, info, source, stdinFiles, extraHeader, preface }) {
  const file = path.join(outDir, `${label}-${name}.txt`);
  const tmp = `${file}.repomix.tmp`;
  const { xml, log } = runRepomix(repoDir, cfg, spec, tmp, stdinFiles);
  fs.rmSync(tmp, { force: true });
  const parsed = parseRepomixLog(log);
  const header = buildHeader({
    repo: label, branch: info.branch, commit: info.commit.slice(0, 12), commitTime: info.commitTime,
    generated: utcMinute(Date.now()), source, bundle: name, extra: extraHeader,
  });
  const text = `${header}\n${preface ? preface + '\n' : ''}\n${xml}`;
  fs.writeFileSync(file, text, 'utf8');
  return {
    name, file, compress: !!spec.compress, include: stdinFiles ? 'changed-files' : spec.include || '',
    bytes: Buffer.byteLength(text, 'utf8'), tokens: parsed.tokens, files: filesInOutput(xml),
    suspicious: parsed.suspicious, flagged: parsed.flagged, header,
  };
}

function fmt(n) { return n == null ? '?' : Number(n).toLocaleString('en-US'); }

export function main(argv) {
  const a = parseArgs(argv);
  const repoDir = path.resolve(a['repo-dir'] || '.');
  const outDir = path.resolve(a.out || path.join(repoDir, '.ai-context-out'));
  const source = a.source || 'local';
  if (!['ci', 'local'].includes(source)) throw new Error('--source must be ci or local');
  fs.mkdirSync(outDir, { recursive: true });
  // A branch cut before the repo was onboarded has no settings of its own: borrow the base branch's.
  let borrowedFrom = null;
  let fallbackText = null;
  if (!fs.existsSync(path.join(repoDir, '.ai-context.json'))) {
    // Repos whose default branch is still "master" are covered too.
    for (const ref of [`origin/${DEFAULTS.baseBranch}`, DEFAULTS.baseBranch, 'origin/master', 'master']) {
      try { fallbackText = git(repoDir, ['show', `${ref}:.ai-context.json`]); borrowedFrom = ref; break; } catch { /* not there */ }
    }
  }
  const cfg = loadConfig(repoDir, fallbackText);
  if (borrowedFrom && !fs.existsSync(path.join(repoDir, cfg.repomixConfig))) {
    try {
      cfg.repomixConfigPath = path.join(outDir, `.repomix-config-from-${borrowedFrom.replace(/^origin\//, '')}.json`);
      fs.writeFileSync(cfg.repomixConfigPath, git(repoDir, ['show', `${borrowedFrom}:${cfg.repomixConfig}`]));
    } catch { delete cfg.repomixConfigPath; }
  }
  const label = safeLabel(cfg.repo || (process.env.GITHUB_REPOSITORY || '').split('/')[1] || originName(repoDir) || path.basename(git(repoDir, ['rev-parse', '--show-toplevel'])));
  const info = gitInfo(repoDir);
  fs.mkdirSync(outDir, { recursive: true });
  const results = [];

  if (a.suggest) {
    const r = packOne({ repoDir, outDir, cfg, label, name: 'suggest-all', spec: { compress: false }, info, source });
    const sizes = fileSizes(fs.readFileSync(r.file, 'utf8'));
    fs.rmSync(r.file, { force: true });
    const s = suggestBundles(sizes, cfg.tokenWarn);
    const byTop = new Map();
    for (const [f, c] of sizes) { const k = f.includes('/') ? f.split('/')[0] + '/' : '(root files)'; byTop.set(k, (byTop.get(k) || 0) + c); }
    console.log(`Whole repo, uncompressed: ${fmt(r.tokens)} tokens (Repomix count), ${r.files.length} files, ${fmt(r.bytes)} bytes`);
    console.log('Estimated tokens per top-level folder (chars/4):');
    [...byTop].sort((x, y) => y[1] - x[1]).forEach(([k, c]) => console.log(`  ${k.padEnd(30)} ${fmt(Math.ceil(c / 4)).padStart(10)}`));
    console.log(`Suggested bundles (budget ${fmt(cfg.tokenWarn)} tokens per uncompressed bundle):`);
    console.log(JSON.stringify(s.bundles.map(({ estTokens, ...b }) => b), null, 2));
    fs.writeFileSync(path.join(outDir, 'suggest.json'), JSON.stringify(s, null, 2));
    return 0;
  }

  if (a.wip) {
    const spec = cfg.wip;
    let stdinFiles = null;
    let preface = '';
    const extra = info.dirty ? { 'Uncommitted changes': 'yes' } : {};
    if (spec.changedOnly) {
      const ch = changedFiles(repoDir, cfg.baseBranch);
      if (!ch) preface = `Note: base branch "${cfg.baseBranch}" not found, so this is the whole configured wip set.`;
      else {
        stdinFiles = ch.existing;
        preface = `${borrowedFrom ? `Settings (.ai-context.json, ${cfg.repomixConfig}) taken from ${borrowedFrom}: this branch predates them.
` : ''}Contents: only files changed on ${info.branch} since its merge base with ${cfg.baseBranch} (${ch.base.slice(0, 12)}), including uncommitted ones: ${ch.existing.length} file(s). Read the main snapshots for everything else.`;
        if (ch.deleted.length) preface += `\nDeleted on this branch: ${ch.deleted.join(', ')}`;
        if (ch.existing.length === 0) {
          const header = buildHeader({ repo: label, branch: info.branch, commit: info.commit.slice(0, 12), commitTime: info.commitTime, generated: utcMinute(Date.now()), source, bundle: 'wip', extra });
          const file = path.join(outDir, `${label}-wip.txt`);
          const text = `${header}\n${preface}\nNo changed files: this branch matches ${cfg.baseBranch}.\n`;
          fs.writeFileSync(file, text);
          results.push({ name: 'wip', file, compress: false, include: 'changed-files', bytes: Buffer.byteLength(text), tokens: 0, files: [], suspicious: 0, flagged: [], header });
        }
      }
    }
    if (results.length === 0) results.push(packOne({ repoDir, outDir, cfg, label, name: 'wip', spec, info, source, stdinFiles, extraHeader: extra, preface }));
  } else {
    const only = a.only ? new Set(a.only.split(',').map((s) => s.trim())) : null;
    for (const b of cfg.bundles) if (!only || only.has(b.name)) results.push(packOne({ repoDir, outDir, cfg, label, name: b.name, spec: b, info, source }));
  }

  let uncovered = [];
  if (!a.wip && !a.only) {
    // Every bundle has an include filter: list everything Repomix would pack, to find what no bundle has.
    let inventory = null;
    if (results.every((r) => r.include)) {
      const tmp = path.join(outDir, `${label}-inventory.tmp`);
      const { xml } = runRepomix(repoDir, cfg, { compress: false, extraArgs: ['--no-directory-structure', '--no-file-summary'] }, tmp, null);
      fs.rmSync(tmp, { force: true });
      inventory = filesInOutput(xml);
    }
    uncovered = uncoveredFiles(results, inventory);
  }
  const summary = { repo: label, commit: info.commit, branch: info.branch, bundles: results.map(({ files, ...r }) => ({ ...r, fileCount: files.length })), uncovered };
  fs.writeFileSync(path.join(outDir, 'summary.json'), JSON.stringify(summary, null, 2));

  const ci = source === 'ci' && process.env.GITHUB_ACTIONS === 'true';
  console.log(`${'file'.padEnd(36)} ${'files'.padStart(6)} ${'bytes'.padStart(12)} ${'tokens'.padStart(10)}`);
  for (const r of results) {
    console.log(`${path.basename(r.file).padEnd(36)} ${String(r.files.length).padStart(6)} ${fmt(r.bytes).padStart(12)} ${fmt(r.tokens).padStart(10)}${r.compress ? '  (compressed)' : ''}`);
    if (r.tokens > cfg.tokenWarn) {
      const msg = r.compress
        ? `${path.basename(r.file)} is ${fmt(r.tokens)} tokens even compressed. Repomix --compress skips languages it can't parse (Kotlin, for one); use a structure map instead: include READMEs and build files with extraArgs ["--include-full-directory-structure"] (see the kit README)`
        : `${path.basename(r.file)} is ${fmt(r.tokens)} tokens, over the ${fmt(cfg.tokenWarn)} target: split it in .ai-context.json`;
      console.log(ci ? `::warning::${msg}` : `WARNING: ${msg}`);
    }
  }
  if (uncovered.length) {
    const msg = `${uncovered.length} file(s) are in no uncompressed bundle (only in the compressed map): ${uncovered.slice(0, 40).join(', ')}${uncovered.length > 40 ? ', ...' : ''}`;
    console.log(ci ? `::warning title=Bundle coverage::${msg}` : `WARNING: ${msg}`);
  }
  const flagged = results.filter((r) => r.suspicious > 0);
  if (flagged.length) {
    for (const r of flagged) {
      const msg = `Repomix security check flagged ${r.suspicious} file(s) in ${path.basename(r.file)}: ${r.flagged.join(', ')}. Remove the secret, or if it is a false positive add the path to "ignore" in repomix.config.json.`;
      console.error(ci ? `::error title=Possible secret::${msg}` : `ERROR: ${msg}`);
    }
    return 2;
  }
  return 0;
}

const isMain = process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url);
if (isMain) {
  try {
    process.exitCode = main(process.argv.slice(2));
  } catch (e) {
    console.error(`bundle.mjs: ${e.message}`);
    process.exitCode = e.exitCode || 1;
  }
}
