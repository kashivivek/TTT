#!/usr/bin/env node
// App Store Connect / Xcode Cloud from this PC (no Mac needed after the one-time workflow setup).
//   node scripts/asc.js app                      check the key sees the TTT app record
//   node scripts/asc.js products                 Xcode Cloud products and their workflows
//   node scripts/asc.js build [branch]            start the iOS workflow on a branch (default ios-release; push main to it first)
//   node scripts/asc.js status [runNumber]        latest (or given) build: each step, errors with file:line
//   node scripts/asc.js wait [runNumber]          poll every 60 s until the build finishes, then print status
//   node scripts/asc.js logs <runNumber> [dir]    download the log bundles
//   node scripts/asc.js testflight                recent uploaded builds and their processing state
//   node scripts/asc.js distribute [buildNumber]  add a build (default newest) to the internal TestFlight group "Team"
//   (wait does this by itself after a successful build, once Apple has processed the upload)
// Credentials: ASC_KEY_ID and ASC_ISSUER_ID in .env.local; the key at ~/.keys/AuthKey_<ASC_KEY_ID>.p8
// (or ASC_KEY_PATH). Optional: ASC_WORKFLOW_ID when the product has more than one workflow.
// Never prints the key. App Store listing and submission: scripts/asc-store.js.
const fs = require('fs');
const os = require('os');
const path = require('path');
const crypto = require('crypto');

const ROOT = path.resolve(__dirname, '..');
function env(name) {
  if (process.env[name]) return process.env[name];
  const file = path.join(ROOT, '.env.local');
  if (!fs.existsSync(file)) return undefined;
  const line = fs.readFileSync(file, 'utf8').split(/\r?\n/).find((l) => l.startsWith(name + '='));
  return line ? line.slice(name.length + 1).replace(/^"|"$/g, '').trim() : undefined;
}

const KEY_ID = env('ASC_KEY_ID');
const ISSUER = env('ASC_ISSUER_ID');
const KEY_PATH = env('ASC_KEY_PATH') || path.join(os.homedir(), '.keys', `AuthKey_${KEY_ID}.p8`);
const API = 'https://api.appstoreconnect.apple.com';

function token() {
  if (!KEY_ID || !ISSUER) throw new Error('Set ASC_KEY_ID and ASC_ISSUER_ID in .env.local');
  if (!fs.existsSync(KEY_PATH)) throw new Error(`API key not found at ${KEY_PATH}`);
  const b64 = (o) => Buffer.from(JSON.stringify(o)).toString('base64url');
  const now = Math.floor(Date.now() / 1000);
  const data = `${b64({ alg: 'ES256', kid: KEY_ID, typ: 'JWT' })}.${b64({ iss: ISSUER, iat: now, exp: now + 1100, aud: 'appstoreconnect-v1' })}`;
  const sig = crypto.sign('sha256', Buffer.from(data), { key: fs.readFileSync(KEY_PATH), dsaEncoding: 'ieee-p1363' });
  return `${data}.${sig.toString('base64url')}`;
}

async function call(method, url, body) {
  const res = await fetch(url.startsWith('http') ? url : API + url, {
    method,
    headers: { Authorization: `Bearer ${token()}`, 'Content-Type': 'application/json' },
    body: body ? JSON.stringify(body) : undefined,
  });
  const text = await res.text();
  if (!res.ok) {
    let detail = text;
    try { detail = JSON.parse(text).errors.map((e) => `${e.title}: ${e.detail}`).join('; '); } catch {}
    throw new Error(`${method} ${url} -> ${res.status} ${detail}`);
  }
  return text ? JSON.parse(text) : {};
}

async function all(url) {
  const out = [];
  for (let next = url; next; ) {
    const page = await call('GET', next);
    out.push(...page.data);
    next = page.links?.next;
  }
  return out;
}

async function product() {
  const products = await all('/v1/ciProducts?limit=50');
  if (!products.length) throw new Error('No Xcode Cloud product yet. Do the one-time workflow setup in Xcode first.');
  return products.find((p) => p.attributes.productType === 'APP') || products[0];
}

async function workflow() {
  const wanted = env('ASC_WORKFLOW_ID');
  if (wanted) return (await call('GET', `/v1/ciWorkflows/${wanted}`)).data;
  const flows = await all(`/v1/ciProducts/${(await product()).id}/workflows?limit=50`);
  if (!flows.length) throw new Error('The Xcode Cloud product has no workflows.');
  if (flows.length > 1) console.log(`Several workflows; using "${flows[0].attributes.name}". Set ASC_WORKFLOW_ID to pick another.`);
  return flows[0];
}

async function run(number) {
  const wf = await workflow();
  const runs = await call('GET', `/v1/ciWorkflows/${wf.id}/buildRuns?limit=${number ? 200 : 1}&sort=-number`);
  const found = number ? runs.data.find((r) => String(r.attributes.number) === String(number)) : runs.data[0];
  if (!found) throw new Error(number ? `Build #${number} not found` : 'No builds yet');
  return found;
}

async function distribute(buildNumber, { waitForProcessing = false } = {}) {
  const appId = (await call('GET', `/v1/ciProducts/${(await product()).id}/app`)).data.id;
  const group = (await all(`/v1/apps/${appId}/betaGroups?limit=50`)).find((g) => g.attributes.name === 'Team');
  if (!group) return console.log('No TestFlight group "Team"; skipping distribution.');
  for (let tries = 0; ; tries++) {
    const q = buildNumber ? `&filter[version]=${buildNumber}` : '';
    const b = (await call('GET', `/v1/builds?filter[app]=${appId}${q}&sort=-uploadedDate&limit=1`)).data[0];
    if (b && b.attributes.processingState === 'VALID') {
      await call('POST', `/v1/betaGroups/${group.id}/relationships/builds`, { data: [{ type: 'builds', id: b.id }] });
      return console.log(`Build ${b.attributes.version} is in TestFlight group "Team" (testers get it in the TestFlight app).`);
    }
    if (!waitForProcessing || tries >= 40) return console.log(b ? `Build ${b.attributes.version} is ${b.attributes.processingState}; run distribute again later.` : 'Build not uploaded yet; run distribute again later.');
    await new Promise((ok) => setTimeout(ok, 60000));
  }
}

function done(r) { return r.attributes.executionProgress === 'COMPLETE'; }

async function printStatus(r) {
  const a = r.attributes;
  console.log(`Build #${a.number}: ${a.executionProgress}${a.completionStatus ? ' ' + a.completionStatus : ''}` +
    `${a.sourceCommit ? ` (commit ${a.sourceCommit.commitSha.slice(0, 7)})` : ''}  started ${a.startedDate || a.createdDate || '-'}`);
  const actions = await all(`/v1/ciBuildRuns/${r.id}/actions?limit=50`);
  for (const act of actions) {
    const x = act.attributes;
    const c = x.issueCounts || {};
    console.log(`  ${x.name} [${x.actionType}]: ${x.executionProgress}${x.completionStatus ? ' ' + x.completionStatus : ''}` +
      ` errors=${c.errors || 0} warnings=${c.warnings || 0} analyzer=${c.analyzerWarnings || 0} testFailures=${c.testFailures || 0}`);
    if ((c.errors || 0) + (c.testFailures || 0) > 0) {
      const issues = await all(`/v1/ciBuildActions/${act.id}/issues?limit=200`);
      for (const i of issues.filter((i) => i.attributes.issueType !== 'WARNING' && i.attributes.issueType !== 'ANALYZER_WARNING')) {
        const s = i.attributes.fileSource;
        console.log(`    ${i.attributes.issueType}: ${s ? `${s.path}:${s.lineNumber} ` : ''}${i.attributes.message}`);
      }
    }
  }
}

async function main() {
  const [cmd, arg, arg2] = process.argv.slice(2);
  if (cmd === 'products') {
    for (const p of await all('/v1/ciProducts?limit=50')) {
      console.log(`${p.attributes.name} (${p.attributes.productType}) id=${p.id}`);
      for (const w of await all(`/v1/ciProducts/${p.id}/workflows?limit=50`))
        console.log(`  workflow "${w.attributes.name}" id=${w.id} enabled=${w.attributes.isEnabled}`);
    }
  } else if (cmd === 'app') {
    const apps = await call('GET', '/v1/apps?filter[bundleId]=online.tvtime.app');
    if (!apps.data.length) console.log('No App Store Connect app with bundle ID online.tvtime.app');
    for (const a of apps.data) console.log(`${a.attributes.name} (${a.attributes.bundleId}) id=${a.id} sku=${a.attributes.sku}`);
  } else if (cmd === 'build') {
    const branch = arg || 'ios-release';
    const wf = await workflow();
    const repo = (await call('GET', `/v1/ciWorkflows/${wf.id}/repository`)).data;
    const refs = await all(`/v1/scmRepositories/${repo.id}/gitReferences?limit=200`);
    const ref = refs.find((r) => r.attributes.canonicalName === `refs/heads/${branch}` || r.attributes.name === branch);
    if (!ref) throw new Error(`Branch ${branch} not found in the Xcode Cloud repository (pushed yet?)`);
    const res = await call('POST', '/v1/ciBuildRuns', {
      data: {
        type: 'ciBuildRuns',
        attributes: { clean: false },
        relationships: {
          workflow: { data: { type: 'ciWorkflows', id: wf.id } },
          sourceBranchOrTag: { data: { type: 'scmGitReferences', id: ref.id } },
        },
      },
    });
    console.log(`Started build #${res.data.attributes.number} of "${wf.attributes.name}" on ${branch}.`);
  } else if (cmd === 'status') {
    await printStatus(await run(arg));
  } else if (cmd === 'wait') {
    let r = await run(arg);
    while (!done(r)) {
      await new Promise((ok) => setTimeout(ok, 60000));
      r = (await call('GET', `/v1/ciBuildRuns/${r.id}`)).data;
    }
    await printStatus(r);
    if (r.attributes.completionStatus === 'SUCCEEDED') await distribute(null, { waitForProcessing: true });
  } else if (cmd === 'logs') {
    if (!arg) throw new Error('Usage: node scripts/asc.js logs <runNumber> [dir]');
    const r = await run(arg);
    const dir = path.resolve(arg2 || path.join(os.tmpdir(), `ttt-xcode-cloud-${arg}`));
    fs.mkdirSync(dir, { recursive: true });
    for (const act of await all(`/v1/ciBuildRuns/${r.id}/actions?limit=50`)) {
      for (const art of await all(`/v1/ciBuildActions/${act.id}/artifacts?limit=50`)) {
        const a = art.attributes;
        if (!/LOG/.test(a.fileType) || !a.downloadUrl) continue;
        const file = path.join(dir, a.fileName);
        fs.writeFileSync(file, Buffer.from(await (await fetch(a.downloadUrl)).arrayBuffer()));
        console.log(`Saved ${file}`);
      }
    }
  } else if (cmd === 'distribute') {
    await distribute(arg);
  } else if (cmd === 'testflight') {
    const p = await call('GET', `/v1/ciProducts/${(await product()).id}/app`);
    const builds = await call('GET', `/v1/builds?filter[app]=${p.data.id}&sort=-uploadedDate&limit=10&include=preReleaseVersion`);
    const versions = Object.fromEntries((builds.included || []).map((v) => [v.id, v.attributes.version]));
    for (const b of builds.data) {
      const v = versions[b.relationships?.preReleaseVersion?.data?.id] || '?';
      console.log(`${v} (${b.attributes.version}) ${b.attributes.processingState} uploaded ${b.attributes.uploadedDate}${b.attributes.expired ? ' expired' : ''}`);
    }
  } else {
    console.log(fs.readFileSync(__filename, 'utf8').split('\n').slice(1, 12).join('\n'));
  }
}

if (require.main === module) main().catch((e) => { console.error(e.message); process.exit(1); });
module.exports = { call, all, env, distribute, token };
