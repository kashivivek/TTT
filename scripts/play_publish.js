// Publishes this app to Google Play.
//   node play_publish.js check                 read tracks, change nothing
//   node play_publish.js release <notes.txt>   upload the built .aab to production
const fs = require('fs');
const os = require('os');
const path = require('path');
const { GoogleAuth } = require('google-auth-library');

const PACKAGE = 'online.tvtime.app';
const KEY = process.env.PLAY_KEY_FILE || path.join(os.homedir(), '.keys', 'niyan-play.json');
// AAB=<path> overrides; the native app builds to native/android/app/build/outputs/bundle/release/.
const AAB = process.env.AAB ? path.resolve(process.env.AAB) : path.resolve(__dirname, '../android/app/build/outputs/bundle/release/app-release.aab');
const API = `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${PACKAGE}`;
const UPLOAD = `https://androidpublisher.googleapis.com/upload/androidpublisher/v3/applications/${PACKAGE}`;

async function main() {
  const [command, arg] = process.argv.slice(2);
  if (!(command === 'check' || (command === 'release' && arg))) {
    throw new Error('Usage: check | release <notes.txt>');
  }

  const auth = new GoogleAuth({ keyFile: KEY, scopes: ['https://www.googleapis.com/auth/androidpublisher'] });
  const client = await auth.getClient();
  const call = async (method, url, options = {}) => (await client.request({ method, url, ...options })).data;

  const edit = `${API}/edits/${(await call('POST', `${API}/edits`)).id}`;
  let committed = false;
  try {
    const tracks = (await call('GET', `${edit}/tracks`)).tracks || [];
    const releases = (name) => tracks.find((t) => t.track === name)?.releases || [];

    if (command === 'check') {
      for (const t of tracks) {
        for (const r of t.releases || []) {
          console.log(`${t.track}: ${r.name || '-'} codes=${(r.versionCodes || []).join(',')} ${r.status}`);
        }
      }
      return;
    }

    if (releases('production').some((r) => r.status !== 'completed')) {
      throw new Error('Production has an unfinished release. Check Play Console first.');
    }
    const notes = fs.readFileSync(arg, 'utf8').trim();
    if (notes.length > 500) throw new Error('Release notes exceed 500 characters.');
    const bundle = await call('POST', `${UPLOAD}/edits/${edit.split('/').pop()}/bundles?uploadType=media`, {
      headers: { 'Content-Type': 'application/octet-stream' },
      body: fs.readFileSync(AAB),
    });
    const track = 'production';
    const release = {
      versionCodes: [String(bundle.versionCode)],
      status: 'completed',
      releaseNotes: [{ language: 'en-US', text: notes }],
    };

    await call('PUT', `${edit}/tracks/${track}`, { data: { track, releases: [release] } });
    await call('POST', `${edit}:commit`);
    committed = true;
    console.log(`Submitted version code ${release.versionCodes[0]} to ${track}.`);
  } finally {
    if (!committed) await call('DELETE', edit).catch(() => {});
  }
}

main().catch((e) => {
  console.error(e.response?.data?.error?.message || e.message);
  process.exit(1);
});
