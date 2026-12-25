#!/usr/bin/env node
// App Store listing and submission for the TTT iPhone app (App Store Connect API; uses scripts/asc.js auth).
//   node scripts/asc-store.js listing          apply store-assets/app-store/listing.json, age rating, review info, newest build
//   node scripts/asc-store.js screenshots <dir> upload <dir>/*.png|jpg as the 6.9" iPhone set (replaces the old set)
//   node scripts/asc-store.js pricing          free, available in every country
//   node scripts/asc-store.js check            what is still missing before submit
//   node scripts/asc-store.js submit           send the version for App Review
// Review contact: ASC_CONTACT_FIRST, ASC_CONTACT_LAST, ASC_CONTACT_EMAIL, ASC_CONTACT_PHONE in .env.local.
// Demo account for Apple: TTT_TEST_EMAIL / TTT_TEST_PASSWORD from .env.local (never printed).
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const { call, all, env, token } = require('./asc');

const APP = '6850987463';
const LISTING = require(path.join(__dirname, '..', 'store-assets', 'app-store', 'listing.json'));
const SCREENSHOT_TYPE = 'APP_IPHONE_67'; // the 6.9"/6.7" slot (1290x2796 or 1320x2868)

async function editableVersion() {
  const vs = await all(`/v1/apps/${APP}/appStoreVersions?filter[platform]=IOS&limit=20`);
  const v = vs.find((x) => ['PREPARE_FOR_SUBMISSION', 'DEVELOPER_REJECTED', 'REJECTED', 'METADATA_REJECTED', 'INVALID_BINARY'].includes(x.attributes.appStoreState));
  if (!v) throw new Error('No editable App Store version (already submitted?). States: ' + vs.map((x) => `${x.attributes.versionString}=${x.attributes.appStoreState}`).join(', '));
  return v;
}

async function appInfo() {
  const infos = await all(`/v1/apps/${APP}/appInfos`);
  return infos.find((i) => i.attributes.state !== 'READY_FOR_DISTRIBUTION' && i.attributes.appStoreState !== 'READY_FOR_SALE') || infos[0];
}

async function newestBuild() {
  const b = await call('GET', `/v1/builds?filter[app]=${APP}&filter[processingState]=VALID&sort=-uploadedDate&limit=1&include=preReleaseVersion`);
  if (!b.data.length) return null;
  return { id: b.data[0].id, number: b.data[0].attributes.version, marketing: b.included?.[0]?.attributes?.version };
}

// Answers for Apple's age rating questionnaire: no objectionable content; user comments exist (moderated, reportable).
const AGE_RATING = {
  alcoholTobaccoOrDrugUseOrReferences: 'NONE', contests: 'NONE', gamblingSimulated: 'NONE', gunsOrOtherWeapons: 'NONE',
  horrorOrFearThemes: 'NONE', matureOrSuggestiveThemes: 'NONE', medicalOrTreatmentInformation: 'NONE',
  profanityOrCrudeHumor: 'NONE', sexualContentGraphicAndNudity: 'NONE', sexualContentOrNudity: 'NONE',
  violenceCartoonOrFantasy: 'NONE', violenceRealistic: 'NONE', violenceRealisticProlongedGraphicOrSadistic: 'NONE',
  advertising: false, gambling: false, lootBox: false, messagingAndChat: false, parentalControls: false,
  unrestrictedWebAccess: false, userGeneratedContent: true, healthOrWellnessTopics: false, ageAssurance: false,
  socialMedia: false, sharedLocation: false, kidsAgeBand: null,
};

async function patch(type, id, attributes, relationships) {
  return call('PATCH', `/v1/${type}/${id}`, { data: { type, id, attributes, ...(relationships ? { relationships } : {}) } });
}

async function listing() {
  const v = await editableVersion();
  const build = await newestBuild();
  if (build?.marketing && v.attributes.versionString !== build.marketing) {
    await patch('appStoreVersions', v.id, { versionString: build.marketing });
    console.log(`Version ${v.attributes.versionString} -> ${build.marketing} (matches the build)`);
  }
  await patch('appStoreVersions', v.id, { copyright: LISTING.copyright, releaseType: 'AFTER_APPROVAL' });

  const locs = await all(`/v1/appStoreVersions/${v.id}/appStoreVersionLocalizations`);
  const loc = locs.find((l) => l.attributes.locale === 'en-US') || locs[0];
  await patch('appStoreVersionLocalizations', loc.id, {
    description: LISTING.description, keywords: LISTING.keywords, promotionalText: LISTING.promotionalText,
    supportUrl: LISTING.supportUrl, marketingUrl: LISTING.marketingUrl,
  });
  console.log('Description, keywords, promotional text, support and marketing URLs set');

  const info = await appInfo();
  const infoLocs = await all(`/v1/appInfos/${info.id}/appInfoLocalizations`);
  const il = infoLocs.find((l) => l.attributes.locale === 'en-US') || infoLocs[0];
  await patch('appInfoLocalizations', il.id, { name: LISTING.name, subtitle: LISTING.subtitle, privacyPolicyUrl: LISTING.privacyPolicyUrl });
  await patch('appInfos', info.id, undefined, {
    primaryCategory: { data: { type: 'appCategories', id: LISTING.primaryCategory } },
    secondaryCategory: { data: { type: 'appCategories', id: LISTING.secondaryCategory } },
  });
  console.log('Name, subtitle, privacy policy URL, categories set');

  await call('PATCH', `/v1/apps/${APP}`, { data: { type: 'apps', id: APP, attributes: { contentRightsDeclaration: 'USES_THIRD_PARTY_CONTENT' } } });
  const age = await call('GET', `/v1/appInfos/${info.id}/ageRatingDeclaration`);
  await patch('ageRatingDeclarations', age.data.id, AGE_RATING);
  console.log('Content rights and age rating answers set');

  const review = {
    contactFirstName: env('ASC_CONTACT_FIRST'), contactLastName: env('ASC_CONTACT_LAST'),
    contactEmail: env('ASC_CONTACT_EMAIL'), contactPhone: env('ASC_CONTACT_PHONE'),
    demoAccountName: env('TTT_TEST_EMAIL'), demoAccountPassword: env('TTT_TEST_PASSWORD'),
    demoAccountRequired: true, notes: LISTING.reviewNotes,
  };
  const missing = Object.entries(review).filter(([, x]) => x === undefined || x === '').map(([k]) => k);
  if (missing.length) console.log(`Review info skipped; missing in .env.local: ${missing.join(', ')}`);
  else {
    const existing = await call('GET', `/v1/appStoreVersions/${v.id}/appStoreReviewDetail`).catch(() => ({ data: null }));
    if (existing.data) await patch('appStoreReviewDetails', existing.data.id, review);
    else await call('POST', '/v1/appStoreReviewDetails', { data: { type: 'appStoreReviewDetails', attributes: review, relationships: { appStoreVersion: { data: { type: 'appStoreVersions', id: v.id } } } } });
    console.log('App Review contact, demo account and notes set');
  }

  if (build) {
    await call('PATCH', `/v1/appStoreVersions/${v.id}/relationships/build`, { data: { type: 'builds', id: build.id } });
    console.log(`Build ${build.marketing} (${build.number}) attached`);
  } else console.log('No processed build yet to attach');
}

async function screenshots(dir) {
  if (!dir) throw new Error('Usage: node scripts/asc-store.js screenshots <dir>');
  const files = fs.readdirSync(dir).filter((f) => /\.(png|jpe?g)$/i.test(f)).sort().slice(0, 10);
  if (!files.length) throw new Error(`No .png/.jpg in ${dir}`);
  const v = await editableVersion();
  const locs = await all(`/v1/appStoreVersions/${v.id}/appStoreVersionLocalizations`);
  const loc = locs.find((l) => l.attributes.locale === 'en-US') || locs[0];
  const sets = await all(`/v1/appStoreVersionLocalizations/${loc.id}/appScreenshotSets`);
  let set = sets.find((s) => s.attributes.screenshotDisplayType === SCREENSHOT_TYPE);
  if (set) for (const old of await all(`/v1/appScreenshotSets/${set.id}/appScreenshots`)) await call('DELETE', `/v1/appScreenshots/${old.id}`);
  else set = (await call('POST', '/v1/appScreenshotSets', { data: { type: 'appScreenshotSets', attributes: { screenshotDisplayType: SCREENSHOT_TYPE }, relationships: { appStoreVersionLocalization: { data: { type: 'appStoreVersionLocalizations', id: loc.id } } } } })).data;

  for (const f of files) {
    const bytes = fs.readFileSync(path.join(dir, f));
    const shot = (await call('POST', '/v1/appScreenshots', { data: { type: 'appScreenshots', attributes: { fileName: f, fileSize: bytes.length }, relationships: { appScreenshotSet: { data: { type: 'appScreenshotSets', id: set.id } } } } })).data;
    for (const op of shot.attributes.uploadOperations) {
      const headers = Object.fromEntries((op.requestHeaders || []).map((h) => [h.name, h.value]));
      const res = await fetch(op.url, { method: op.method, headers, body: bytes.subarray(op.offset, op.offset + op.length) });
      if (!res.ok) throw new Error(`Upload of ${f} failed: ${res.status}`);
    }
    const md5 = crypto.createHash('md5').update(bytes).digest('hex');
    await patch('appScreenshots', shot.id, { uploaded: true, sourceFileChecksum: md5 });
    console.log(`Uploaded ${f}`);
  }
}

async function pricing() {
  const points = await call('GET', `/v1/apps/${APP}/appPricePoints?filter[territory]=USA&limit=200`);
  const free = points.data.find((p) => Number(p.attributes.customerPrice) === 0);
  if (!free) throw new Error('No free price point found');
  await call('POST', '/v1/appPriceSchedules', {
    data: {
      type: 'appPriceSchedules',
      relationships: {
        app: { data: { type: 'apps', id: APP } },
        baseTerritory: { data: { type: 'territories', id: 'USA' } },
        manualPrices: { data: [{ type: 'appPrices', id: '${free}' }] },
      },
    },
    included: [{ type: 'appPrices', id: '${free}', attributes: { startDate: null }, relationships: { appPricePoint: { data: { type: 'appPricePoints', id: free.id } } } }],
  });
  console.log('Price: Free');
  const territories = await all('/v1/territories?limit=200');
  await call('POST', '/v2/appAvailabilities', {
    data: {
      type: 'appAvailabilities',
      attributes: { availableInNewTerritories: true },
      relationships: {
        app: { data: { type: 'apps', id: APP } },
        territoryAvailabilities: { data: territories.map((t, i) => ({ type: 'territoryAvailabilities', id: `\${t${i}}` })) },
      },
    },
    included: territories.map((t, i) => ({
      type: 'territoryAvailabilities', id: `\${t${i}}`, attributes: { available: true },
      relationships: { territory: { data: { type: 'territories', id: t.id } } },
    })),
  }).then(() => console.log(`Available in ${territories.length} countries and regions`))
    .catch((e) => { if (/already exists|409/.test(e.message)) console.log('Availability was already set'); else throw e; });
}

async function check() {
  const v = await editableVersion();
  const a = v.attributes;
  console.log(`Version ${a.versionString}: ${a.appStoreState}`);
  const build = await call('GET', `/v1/appStoreVersions/${v.id}/build`).catch(() => ({ data: null }));
  console.log(`Build: ${build.data ? build.data.attributes.version : 'MISSING'}`);
  const locs = await all(`/v1/appStoreVersions/${v.id}/appStoreVersionLocalizations`);
  for (const l of locs) {
    const sets = await all(`/v1/appStoreVersionLocalizations/${l.id}/appScreenshotSets`);
    const counts = await Promise.all(sets.map(async (s) => `${s.attributes.screenshotDisplayType}=${(await all(`/v1/appScreenshotSets/${s.id}/appScreenshots`)).length}`));
    console.log(`${l.attributes.locale}: description ${l.attributes.description ? 'ok' : 'MISSING'}, keywords ${l.attributes.keywords ? 'ok' : 'MISSING'}, screenshots ${counts.join(' ') || 'MISSING'}`);
  }
  const rd = await call('GET', `/v1/appStoreVersions/${v.id}/appStoreReviewDetail`).catch(() => ({ data: null }));
  console.log(`Review info: ${rd.data ? 'ok' : 'MISSING'}`);
  console.log('Also needed in the browser (no API): App Privacy answers (App Store Connect > TTT > App Privacy).');
}

async function submit() {
  const v = await editableVersion();
  // Reuse a draft submission left by an earlier attempt (Apple allows only one open draft).
  const drafts = (await call('GET', `/v1/apps/${APP}/reviewSubmissions?filter[platform]=IOS&filter[state]=READY_FOR_REVIEW&limit=5`)).data;
  const sub = drafts[0] || (await call('POST', '/v1/reviewSubmissions', { data: { type: 'reviewSubmissions', attributes: { platform: 'IOS' }, relationships: { app: { data: { type: 'apps', id: APP } } } } })).data;
  const items = (await call('GET', `/v1/reviewSubmissions/${sub.id}/items`)).data;
  if (!items.length) {
    const res = await fetch('https://api.appstoreconnect.apple.com/v1/reviewSubmissionItems', {
      method: 'POST',
      headers: { Authorization: `Bearer ${token()}`, 'Content-Type': 'application/json' },
      body: JSON.stringify({ data: { type: 'reviewSubmissionItems', relationships: { reviewSubmission: { data: { type: 'reviewSubmissions', id: sub.id } }, appStoreVersion: { data: { type: 'appStoreVersions', id: v.id } } } } }),
    });
    if (!res.ok) {
      const body = await res.json().catch(() => ({}));
      const reasons = (body.errors || []).flatMap((e) => [e.detail, ...Object.values(e.meta?.associatedErrors || {}).flat().map((a) => `  - ${a.code}: ${a.detail}`)]);
      throw new Error(`Apple refused the submission:\n${reasons.join('\n')}`);
    }
  }
  await patch('reviewSubmissions', sub.id, { submitted: true });
  console.log(`Version ${v.attributes.versionString} submitted for App Review.`);
}

const commands = { listing, screenshots, pricing, check, submit };
const [cmd, arg] = process.argv.slice(2);
if (!commands[cmd]) console.log(fs.readFileSync(__filename, 'utf8').split('\n').slice(1, 10).join('\n'));
else commands[cmd](arg).catch((e) => { console.error(e.message); process.exit(1); });
