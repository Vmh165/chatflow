const buckets = new Map();
let operations = 0;

function rateLimit({ windowMs = 60_000, max = 10 } = {}) {
  return (req, res, next) => {
    const now = Date.now();
    if (++operations % 512 === 0) {
      for (const [bucketKey, value] of buckets) if (value.expiresAt <= now) buckets.delete(bucketKey);
    }
    const routeKey = req.route?.path || req.path;
    const key = `${req.ip}:${req.method}:${req.baseUrl}${routeKey}`;
    let bucket = buckets.get(key);
    if (!bucket || bucket.expiresAt <= now) {
      bucket = { count: 0, expiresAt: now + windowMs };
      buckets.set(key, bucket);
    }
    bucket.count += 1;
    res.set("RateLimit-Limit", String(max));
    res.set("RateLimit-Remaining", String(Math.max(0, max - bucket.count)));
    if (bucket.count > max) {
      return res.status(429).json({ code: "RATE_LIMITED", message: "Quá nhiều yêu cầu. Vui lòng thử lại sau." });
    }
    return next();
  };
}

module.exports = rateLimit;
