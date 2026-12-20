const crypto = require('node:crypto');

// Etiqueta VAST oficial de Google IMA SDK (pre-roll omitible tras 5s). En producción se reemplaza por ADS_IMA_VAST_TAG_URL de Google Ad Manager.
const GOOGLE_IMA_SAMPLE_VAST_TAG =
  'https://pubads.g.doubleclick.net/gampad/ads?iu=/21775744923/external/single_preroll_skippable' +
  '&sz=640x480&ciu_szs=300x250%2C728x90&gdfp_req=1&output=vast&unviewed_position_start=1&env=vp&impl=s';

const DEFAULT_CAMPAIGNS = [
  {
    id: 'camp-davinci-studio',
    sponsor: 'Blackmagic Design',
    title: 'DaVinci Resolve Studio 19',
    headline: 'Etalonaje HDR, reducción de ruido por IA y edición colaborativa en tiempo real.',
    ctaText: 'Conocer Studio',
    targetUrl: 'https://www.blackmagicdesign.com/products/davinciresolve',
    placement: 'both',
    badge: 'Patrocinado · Postproducción',
    accentColor: '#6366f1',
    cpmUsd: 4.8,
    cpcUsd: 0.22,
    skipAfterSeconds: 5,
    active: true
  },
  {
    id: 'camp-artlist-pro',
    sponsor: 'Artlist.io',
    title: 'Música, SFX y Footage 8K sin reclamos de copyright',
    headline: 'Licencia universal para comerciales, YouTube y entregas a clientes de agencia.',
    ctaText: 'Explorar catálogo',
    targetUrl: 'https://artlist.io',
    placement: 'both',
    badge: 'Patrocinado · Audio & Stock',
    accentColor: '#0ea5e9',
    cpmUsd: 4.2,
    cpcUsd: 0.18,
    skipAfterSeconds: 5,
    active: true
  },
  {
    id: 'camp-framenote-pro',
    sponsor: 'FrameNote Pro',
    title: 'Elimina los anuncios y amplía tu espacio a 50 GB',
    headline: 'Pasa a FrameNote Pro o Studio para revisiones sin publicidad y hasta 250 GB por equipo.',
    ctaText: 'Mejorar plan',
    targetUrl: '#/billing',
    placement: 'both',
    badge: 'FrameNote · Sin anuncios',
    accentColor: '#10b981',
    cpmUsd: 2.5,
    cpcUsd: 0.10,
    skipAfterSeconds: 5,
    active: true
  }
];

const VALID_PLACEMENTS = new Set(['dashboard_banner', 'video_preroll']);
const VALID_EVENTS = new Set(['IMPRESSION', 'STARTED', 'COMPLETED', 'SKIPPED', 'CLICKED']);

function calculateEventRevenueUsd(eventType, placement, campaign) {
  const cpm = campaign?.cpmUsd ?? (placement === 'video_preroll' ? 4.5 : 1.5);
  const cpc = campaign?.cpcUsd ?? 0.18;
  switch (eventType) {
    case 'IMPRESSION':
      return placement === 'dashboard_banner' ? Number((cpm / 1000).toFixed(5)) : 0;
    case 'STARTED':
      return Number(((cpm * 0.4) / 1000).toFixed(5));
    case 'COMPLETED':
      return Number(((cpm * 0.6) / 1000).toFixed(5));
    case 'CLICKED':
      return Number(cpc.toFixed(5));
    default:
      return 0;
  }
}

function buildVastTagUrl(configuredTag) {
  const base = (configuredTag && configuredTag.trim()) ? configuredTag.trim() : GOOGLE_IMA_SAMPLE_VAST_TAG;
  const separator = base.includes('?') ? '&' : '?';
  return base.includes('correlator=') ? base : `${base}${separator}correlator=${Date.now()}`;
}

function buildVastXml(campaign, appUrl, mediaSampleUrl) {
  const safeTitle = escapeXml(campaign.title);
  const safeSponsor = escapeXml(campaign.sponsor);
  const safeTarget = escapeXml(campaign.targetUrl.startsWith('#') ? `${appUrl}/${campaign.targetUrl}` : campaign.targetUrl);
  const safeMedia = escapeXml(mediaSampleUrl);
  return `<?xml version="1.0" encoding="UTF-8"?>
<VAST version="3.0">
  <Ad id="${escapeXml(campaign.id)}">
    <InLine>
      <AdSystem>FrameNote AdServer</AdSystem>
      <AdTitle>${safeTitle}</AdTitle>
      <Description>${escapeXml(campaign.headline)}</Description>
      <Advertiser>${safeSponsor}</Advertiser>
      <Creatives>
        <Creative sequence="1">
          <Linear skipoffset="00:00:05">
            <Duration>00:00:10</Duration>
            <VideoClicks>
              <ClickThrough><![CDATA[${safeTarget}]]></ClickThrough>
            </VideoClicks>
            <MediaFiles>
              <MediaFile delivery="progressive" type="video/mp4" width="1280" height="720">
                <![CDATA[${safeMedia}]]>
              </MediaFile>
            </MediaFiles>
          </Linear>
        </Creative>
      </Creatives>
    </InLine>
  </Ad>
</VAST>`;
}

function escapeXml(str) {
  return String(str ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&apos;');
}

function pickCampaign(campaigns, placement) {
  const eligible = campaigns.filter(c => c.active && (c.placement === 'both' || c.placement === placement));
  if (eligible.length === 0) return DEFAULT_CAMPAIGNS[0];
  const idx = crypto.randomInt(0, eligible.length);
  return eligible[idx];
}

module.exports = {
  GOOGLE_IMA_SAMPLE_VAST_TAG,
  DEFAULT_CAMPAIGNS,
  VALID_PLACEMENTS,
  VALID_EVENTS,
  calculateEventRevenueUsd,
  buildVastTagUrl,
  buildVastXml,
  pickCampaign
};
