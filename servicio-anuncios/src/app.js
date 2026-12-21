const express = require('express');
const crypto = require('node:crypto');
const {
  VALID_PLACEMENTS,
  VALID_EVENTS,
  calculateEventRevenueUsd,
  buildVastTagUrl,
  buildVastXml,
  pickCampaign
} = require('./domain');

function createApp({ store, frequencyLimiter, planResolver, config }) {
  const app = express();
  app.use(express.json({ limit: '256kb' }));

  // Salud para Docker Compose y API Gateway
  app.get(['/actuator/health', '/health'], async (_req, res) => {
    try {
      const dbOk = await store.ping();
      const redisOk = await frequencyLimiter.ping();
      res.json({
        status: dbOk ? 'UP' : 'DOWN',
        language: 'Node.js',
        database: config.isAtlas ? 'mongodb-atlas' : 'mongodb-local',
        cache: redisOk ? 'redis' : 'memory-fallback',
        monetizationProviders: ['GOOGLE_IMA_SDK', 'GOOGLE_ADSENSE', 'FRAMENOTE_VAST']
      });
    } catch (err) {
      res.status(503).json({ status: 'DOWN', error: err.message });
    }
  });

  // Especificación OpenAPI 3.0 agregada en el Swagger del API Gateway
  app.get('/v3/api-docs', (_req, res) => {
    res.json({
      openapi: '3.0.3',
      info: {
        title: 'FrameNote · Servicio Anuncios (Node.js + MongoDB Atlas + Redis + Google IMA SDK)',
        version: '2.0.0',
        description: 'Servidor de decisiones publicitarias VAST/IMA y AdSense. Exime a planes PRO/STUDIO y aplica control de frecuencia en Redis.'
      },
      paths: {
        '/api/ads/decision': { get: { summary: 'Decide si mostrar anuncio según plan del espacio y frecuencia en Redis' } },
        '/api/ads/events': { post: { summary: 'Registra impresiones, inicios, omisiones, finalizaciones y clics (CPM/CPC)' } },
        '/api/ads/metrics': { get: { summary: 'Métricas de monetización en tiempo real desde MongoDB Atlas' } },
        '/api/ads/campaigns': { get: { summary: 'Lista campañas activas' }, post: { summary: 'Crea una campaña publicitaria' } },
        '/api/ads/vast.xml': { get: { summary: 'Documento XML estándar IAB VAST 3.0 para reproductores compatibles' } }
      }
    });
  });

  // Endpoint público IAB VAST 3.0 XML
  app.get('/api/ads/vast.xml', async (req, res) => {
    const campaigns = await store.listCampaigns();
    const selected = campaigns.find(c => c.id === req.query.campaignId) || pickCampaign(campaigns, 'video_preroll');
    const sampleVideo = config.fallbackVideoUrl || 'https://storage.googleapis.com/gvabox/media/samples/stock.mp4';
    res.set('Content-Type', 'application/xml; charset=utf-8');
    res.send(buildVastXml(selected, config.appUrl, sampleVideo));
  });

  // Decisión de anuncio (consume servicio-espacios y Redis)
  app.get('/api/ads/decision', async (req, res) => {
    const accountId = requireGatewayAccount(req, res);
    if (!accountId) return;

    const placement = String(req.query.placement || 'dashboard_banner');
    if (!VALID_PLACEMENTS.has(placement)) {
      return res.status(400).json({ error: 'Ubicación de anuncio inválida', code: 'RULE_VIOLATION' });
    }

    const workspaceId = req.query.workspaceId ? String(req.query.workspaceId) : '';
    const projectId = req.query.projectId ? String(req.query.projectId) : '';

    // 1. Consultar plan vigente al microservicio de espacios
    const planInfo = await planResolver.resolvePlan(accountId, workspaceId, projectId);
    if (planInfo.adsFree) {
      return res.json({
        showAd: false,
        plan: planInfo.plan,
        placement,
        reason: 'PREMIUM_NO_ADS'
      });
    }

    // 2. Control de frecuencia en Redis para anuncios pre-roll de video
    if (placement === 'video_preroll') {
      const remainingCooldown = await frequencyLimiter.remainingSeconds(accountId, placement);
      if (remainingCooldown > 0) {
        return res.json({
          showAd: false,
          plan: planInfo.plan,
          placement,
          reason: 'FREQUENCY_CAP',
          nextAvailableInSeconds: remainingCooldown
        });
      }
    }

    // 3. Seleccionar campaña y configuración de Google IMA SDK / AdSense
    const campaigns = await store.listCampaigns();
    const campaign = pickCampaign(campaigns, placement);

    if (placement === 'video_preroll') {
      return res.json({
        showAd: true,
        plan: planInfo.plan,
        placement,
        provider: 'GOOGLE_IMA',
        imaVastTagUrl: buildVastTagUrl(config.imaVastTagUrl),
        localVastXmlUrl: `/api/ads/vast.xml?campaignId=${encodeURIComponent(campaign.id)}`,
        skipAfterSeconds: campaign.skipAfterSeconds || 5,
        cooldownSeconds: config.prerollCooldownSeconds,
        fallbackCreative: campaign
      });
    }

    return res.json({
      showAd: true,
      plan: planInfo.plan,
      placement,
      provider: config.adsenseClientId ? 'GOOGLE_ADSENSE' : 'FRAMENOTE_AD_SERVER',
      adsense: config.adsenseClientId
        ? { clientId: config.adsenseClientId, slotId: config.adsenseBannerSlot || '' }
        : null,
      creative: campaign
    });
  });

  // Registro de eventos de monetización (impresiones, clics, completados, omitidos)
  app.post('/api/ads/events', async (req, res) => {
    const accountId = requireGatewayAccount(req, res);
    if (!accountId) return;

    const { eventType, placement, campaignId, provider, videoVersionId } = req.body || {};
    if (!VALID_EVENTS.has(eventType) || !VALID_PLACEMENTS.has(placement)) {
      return res.status(400).json({ error: 'Evento o ubicación publicitaria inválida', code: 'RULE_VIOLATION' });
    }

    const campaigns = await store.listCampaigns();
    const campaign = campaigns.find(c => c.id === campaignId) || campaigns[0];
    const revenueUsd = calculateEventRevenueUsd(eventType, placement, campaign);

    if (placement === 'video_preroll' && (eventType === 'STARTED' || eventType === 'IMPRESSION')) {
      await frequencyLimiter.markShown(accountId, placement, config.prerollCooldownSeconds);
    }

    const eventDoc = {
      id: crypto.randomUUID(),
      accountId,
      eventType,
      placement,
      provider: provider || 'GOOGLE_IMA',
      campaignId: campaign ? campaign.id : 'google-ima-network',
      videoVersionId: videoVersionId || null,
      estimatedRevenueUsd: revenueUsd,
      createdAt: new Date().toISOString()
    };

    await store.recordEvent(eventDoc);
    res.json({ recorded: true, estimatedRevenueUsd: revenueUsd });
  });

  // Verificación de rol administrador de plataforma (usado por Angular para mostrar/ocultar la consola de anuncios)
  app.get('/api/ads/admin/status', (req, res) => {
    const accountId = requireGatewayAccount(req, res);
    if (!accountId) return;
    res.json({ isAdmin: isPlatformAdmin(req, config) });
  });

  // Analítica de monetización desde MongoDB Atlas (EXCLUSIVO administrador de la plataforma)
  app.get('/api/ads/metrics', async (req, res) => {
    if (!requirePlatformAdmin(req, res, config)) return;
    const metrics = await store.getMetrics();
    res.json(metrics);
  });

  // Catálogo y creación de campañas (EXCLUSIVO administrador de la plataforma)
  app.get('/api/ads/campaigns', async (req, res) => {
    if (!requirePlatformAdmin(req, res, config)) return;
    res.json(await store.listCampaigns());
  });

  app.post('/api/ads/campaigns', async (req, res) => {
    const accountId = requirePlatformAdmin(req, res, config);
    if (!accountId) return;

    const { sponsor, title, headline, ctaText, targetUrl, placement } = req.body || {};
    if (!sponsor || !title || !headline || !targetUrl) {
      return res.status(400).json({ error: 'Completa patrocinador, título, descripción y enlace', code: 'RULE_VIOLATION' });
    }
    const created = {
      id: 'camp-' + crypto.randomUUID().slice(0, 8),
      sponsor: String(sponsor).trim().slice(0, 80),
      title: String(title).trim().slice(0, 120),
      headline: String(headline).trim().slice(0, 240),
      ctaText: String(ctaText || 'Ver más').trim().slice(0, 40),
      targetUrl: String(targetUrl).trim().slice(0, 300),
      placement: VALID_PLACEMENTS.has(placement) ? placement : 'both',
      badge: `Patrocinado · ${String(sponsor).trim().slice(0, 30)}`,
      accentColor: '#6366f1',
      cpmUsd: 4.5,
      cpcUsd: 0.2,
      skipAfterSeconds: 5,
      active: true,
      createdBy: accountId
    };
    await store.saveCampaign(created);
    res.status(201).json(created);
  });

  return app;
}

function isPlatformAdmin(req, config) {
  const email = (req.header('X-Account-Email') || '').trim().toLowerCase();
  const allowed = config?.adminEmails;
  if (!email || !allowed || allowed.size === 0) return false;
  return allowed.has(email);
}

function requirePlatformAdmin(req, res, config) {
  const accountId = requireGatewayAccount(req, res);
  if (!accountId) return null;
  if (!isPlatformAdmin(req, config)) {
    res.status(403).json({
      error: 'Solo el administrador de la plataforma puede gestionar campañas y métricas publicitarias',
      code: 'FORBIDDEN'
    });
    return null;
  }
  return accountId;
}

function requireGatewayAccount(req, res) {
  const accountId = (req.header('X-Account-Id') || '').trim();
  if (!accountId) {
    res.status(401).json({
      error: 'Acceso permitido únicamente a través del API Gateway autenticado',
      code: 'AUTHENTICATION_FAILED'
    });
    return null;
  }
  return accountId;
}

module.exports = { createApp };
