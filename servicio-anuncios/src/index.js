const { MongoClient } = require('mongodb');
const { createClient } = require('redis');
const { createApp } = require('./app');
const { DEFAULT_CAMPAIGNS } = require('./domain');

class MongoAdStore {
  constructor(db) {
    this.db = db;
    this.campaigns = db.collection('campaigns');
    this.events = db.collection('ad_events');
  }

  async init() {
    await this.campaigns.createIndex({ id: 1 }, { unique: true });
    await this.events.createIndex({ createdAt: -1 });
    await this.events.createIndex({ eventType: 1, placement: 1 });

    const count = await this.campaigns.countDocuments();
    if (count === 0) {
      await this.campaigns.insertMany(DEFAULT_CAMPAIGNS.map(c => ({ ...c })));
    }
  }

  async ping() {
    await this.db.command({ ping: 1 });
    return true;
  }

  async listCampaigns() {
    return this.campaigns.find({}, { projection: { _id: 0 } }).toArray();
  }

  async saveCampaign(campaign) {
    await this.campaigns.updateOne({ id: campaign.id }, { $set: campaign }, { upsert: true });
  }

  async recordEvent(eventDoc) {
    await this.events.insertOne({ ...eventDoc });
  }

  async getMetrics() {
    const pipeline = [
      {
        $group: {
          _id: '$eventType',
          count: { $sum: 1 },
          revenue: { $sum: '$estimatedRevenueUsd' }
        }
      }
    ];
    const grouped = await this.events.aggregate(pipeline).toArray();
    const counts = { IMPRESSION: 0, STARTED: 0, COMPLETED: 0, SKIPPED: 0, CLICKED: 0 };
    let totalRevenue = 0;
    for (const row of grouped) {
      if (counts[row._id] !== undefined) counts[row._id] = row.count;
      totalRevenue += row.revenue || 0;
    }
    const totalViews = counts.IMPRESSION + counts.STARTED;
    const ctrPercent = totalViews > 0 ? Number(((counts.CLICKED / totalViews) * 100).toFixed(2)) : 0;

    const recentEvents = await this.events
      .find({}, { projection: { _id: 0 } })
      .sort({ createdAt: -1 })
      .limit(15)
      .toArray();

    return {
      impressions: counts.IMPRESSION,
      videoStarts: counts.STARTED,
      videoCompletions: counts.COMPLETED,
      skips: counts.SKIPPED,
      clicks: counts.CLICKED,
      ctrPercent,
      estimatedRevenueUsd: Number(totalRevenue.toFixed(4)),
      recentEvents
    };
  }
}

class RedisFrequencyLimiter {
  constructor(redisClient) {
    this.redis = redisClient;
    this.memoryFallback = new Map();
  }

  async ping() {
    if (this.redis && this.redis.isOpen) {
      await this.redis.ping();
      return true;
    }
    return false;
  }

  async remainingSeconds(accountId, placement) {
    const key = `ads:cap:${accountId}:${placement}`;
    if (this.redis && this.redis.isOpen) {
      const ttl = await this.redis.ttl(key);
      return ttl > 0 ? ttl : 0;
    }
    const exp = this.memoryFallback.get(key) || 0;
    const diff = Math.ceil((exp - Date.now()) / 1000);
    return diff > 0 ? diff : 0;
  }

  async markShown(accountId, placement, ttlSeconds) {
    if (ttlSeconds <= 0) return;
    const key = `ads:cap:${accountId}:${placement}`;
    if (this.redis && this.redis.isOpen) {
      await this.redis.set(key, '1', { EX: ttlSeconds });
      return;
    }
    this.memoryFallback.set(key, Date.now() + ttlSeconds * 1000);
  }
}

class HttpPlanResolver {
  constructor(espaciosUrl, internalToken) {
    this.espaciosUrl = espaciosUrl.replace(/\/$/, '');
    this.internalToken = internalToken;
  }

  async resolvePlan(accountId, workspaceId, projectId) {
    try {
      const params = new URLSearchParams();
      if (workspaceId) params.set('workspaceId', workspaceId);
      if (projectId) params.set('projectId', projectId);
      const qs = params.toString() ? `?${params.toString()}` : '';
      const response = await fetch(`${this.espaciosUrl}/internal/accounts/${encodeURIComponent(accountId)}/plan${qs}`, {
        headers: { 'X-Internal-Token': this.internalToken },
        signal: AbortSignal.timeout(3500)
      });
      if (!response.ok) return { plan: 'FREE', adsFree: false };
      return await response.json();
    } catch (_err) {
      return { plan: 'FREE', adsFree: false };
    }
  }
}

async function start() {
  const port = Number(process.env.PORT || 8087);
  const mongoUri = (process.env.MONGODB_URI || 'mongodb://mongo:27017').trim();
  const mongoDbName = (process.env.MONGODB_DB_ANUNCIOS || 'framenote_anuncios').trim();
  const redisUrl = (process.env.REDIS_URL || 'redis://redis:6379').trim();
  const espaciosUrl = (process.env.ESPACIOS_URL || 'http://servicio-espacios:8082').trim();
  const internalToken = (process.env.INTERNAL_TOKEN || 'dev-only-internal-token-0123456789').trim();

  const isAtlas = mongoUri.startsWith('mongodb+srv://') || mongoUri.includes('mongodb.net');
  const mongoClient = new MongoClient(mongoUri, {
    appName: 'framenote-servicio-anuncios-node',
    serverSelectionTimeoutMS: 15000
  });
  await mongoClient.connect();
  const store = new MongoAdStore(mongoClient.db(mongoDbName));
  await store.init();

  let redisClient = null;
  try {
    redisClient = createClient({ url: redisUrl, socket: { connectTimeout: 4000 } });
    redisClient.on('error', err => console.warn('[REDIS-WARN]', err.message));
    await redisClient.connect();
  } catch (err) {
    console.warn('[REDIS-FALLBACK] Usando control de frecuencia en memoria:', err.message);
  }

  const app = createApp({
    store,
    frequencyLimiter: new RedisFrequencyLimiter(redisClient),
    planResolver: new HttpPlanResolver(espaciosUrl, internalToken),
    config: {
      isAtlas,
      appUrl: process.env.APP_URL || 'http://localhost:3000',
      imaVastTagUrl: process.env.ADS_IMA_VAST_TAG_URL || '',
      adsenseClientId: process.env.ADSENSE_CLIENT_ID || '',
      adsenseBannerSlot: process.env.ADSENSE_BANNER_SLOT || '',
      prerollCooldownSeconds: Number(process.env.ADS_PREROLL_COOLDOWN_SEC || 90),
      adminEmails: new Set(
        (process.env.ADMIN_EMAILS || '')
          .split(',')
          .map(e => e.trim().toLowerCase())
          .filter(Boolean)
      )
    }
  });

  const server = app.listen(port, () => {
    console.log(`servicio-anuncios (Node.js) escuchando en :${port} · MongoDB=${mongoDbName} (Atlas=${isAtlas})`);
  });

  const shutdown = async () => {
    server.close();
    if (redisClient && redisClient.isOpen) await redisClient.quit();
    await mongoClient.close();
    process.exit(0);
  };
  process.on('SIGTERM', shutdown);
  process.on('SIGINT', shutdown);
}

if (require.main === module) {
  start().catch(err => {
    console.error('Fallo al iniciar servicio-anuncios:', err);
    process.exit(1);
  });
}

module.exports = { MongoAdStore, RedisFrequencyLimiter, HttpPlanResolver };
