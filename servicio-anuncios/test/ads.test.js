const test = require('node:test');
const assert = require('node:assert/strict');
const http = require('node:http');
const { createApp } = require('../src/app');
const { DEFAULT_CAMPAIGNS } = require('../src/domain');

function createInMemoryDeps(plan = 'FREE') {
  const campaigns = DEFAULT_CAMPAIGNS.map(c => ({ ...c }));
  const events = [];
  const cooldowns = new Map();

  return {
    store: {
      ping: async () => true,
      listCampaigns: async () => campaigns,
      saveCampaign: async c => campaigns.push(c),
      recordEvent: async e => events.push(e),
      getMetrics: async () => ({
        impressions: events.filter(e => e.eventType === 'IMPRESSION').length,
        videoStarts: events.filter(e => e.eventType === 'STARTED').length,
        clicks: events.filter(e => e.eventType === 'CLICKED').length,
        estimatedRevenueUsd: Number(events.reduce((s, e) => s + e.estimatedRevenueUsd, 0).toFixed(4))
      })
    },
    frequencyLimiter: {
      ping: async () => true,
      remainingSeconds: async (acc, pl) => cooldowns.get(`${acc}:${pl}`) || 0,
      markShown: async (acc, pl, sec) => cooldowns.set(`${acc}:${pl}`, sec)
    },
    planResolver: {
      resolvePlan: async () => ({ plan, adsFree: plan !== 'FREE' })
    },
    config: {
      isAtlas: true,
      appUrl: 'http://localhost:3000',
      imaVastTagUrl: '',
      adsenseClientId: '',
      adsenseBannerSlot: '',
      prerollCooldownSeconds: 90,
      adminEmails: new Set(['admin@framenote.dev'])
    }
  };
}

async function request(app, method, path, headers = {}, body = null) {
  const server = http.createServer(app);
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
  const { port } = server.address();
  try {
    const res = await fetch(`http://127.0.0.1:${port}${path}`, {
      method,
      headers: { ...(body ? { 'Content-Type': 'application/json' } : {}), ...headers },
      body: body ? JSON.stringify(body) : undefined
    });
    const text = await res.text();
    let json = null;
    try { json = JSON.parse(text); } catch {}
    return { status: res.status, text, json };
  } finally {
    server.close();
  }
}

test('muestra anuncio Google IMA VAST a usuarios en plan FREE y aplica límite de frecuencia', async () => {
  const app = createApp(createInMemoryDeps('FREE'));

  const first = await request(app, 'GET', '/api/ads/decision?placement=video_preroll', { 'X-Account-Id': 'u-free' });
  assert.equal(first.status, 200);
  assert.equal(first.json.showAd, true);
  assert.equal(first.json.provider, 'GOOGLE_IMA');
  assert.ok(first.json.imaVastTagUrl.includes('output=vast'));

  const evt = await request(app, 'POST', '/api/ads/events', { 'X-Account-Id': 'u-free' }, {
    eventType: 'STARTED',
    placement: 'video_preroll',
    provider: 'GOOGLE_IMA'
  });
  assert.equal(evt.status, 200);
  assert.ok(evt.json.estimatedRevenueUsd > 0);

  const second = await request(app, 'GET', '/api/ads/decision?placement=video_preroll', { 'X-Account-Id': 'u-free' });
  assert.equal(second.json.showAd, false);
  assert.equal(second.json.reason, 'FREQUENCY_CAP');
});

test('oculta todos los anuncios cuando el espacio tiene plan PRO o STUDIO', async () => {
  const app = createApp(createInMemoryDeps('PRO'));
  const res = await request(app, 'GET', '/api/ads/decision?placement=dashboard_banner', { 'X-Account-Id': 'u-pro' });
  assert.equal(res.status, 200);
  assert.equal(res.json.showAd, false);
  assert.equal(res.json.reason, 'PREMIUM_NO_ADS');
});

test('genera XML estándar IAB VAST 3.0 válido', async () => {
  const app = createApp(createInMemoryDeps('FREE'));
  const res = await request(app, 'GET', '/api/ads/vast.xml');
  assert.equal(res.status, 200);
  assert.ok(res.text.includes('<VAST version="3.0">'));
  assert.ok(res.text.includes('<Linear skipoffset="00:00:05">'));
});

test('bloquea métricas y campañas a usuarios normales y las permite solo al administrador', async () => {
  const app = createApp(createInMemoryDeps('FREE'));
  const denied = await request(app, 'GET', '/api/ads/metrics', {
    'X-Account-Id': 'u-normal',
    'X-Account-Email': 'cliente@correo.com'
  });
  assert.equal(denied.status, 403);

  const allowed = await request(app, 'GET', '/api/ads/metrics', {
    'X-Account-Id': 'u-admin',
    'X-Account-Email': 'admin@framenote.dev'
  });
  assert.equal(allowed.status, 200);
});
