const assert = require("node:assert/strict");
const { test } = require("node:test");
const rateLimit = require("../src/middleware/rateLimit");

let testSequence = 0;
const uniqueIp = () => `rate-limit-test-${process.pid}-${++testSequence}`;

function makeRequest({ ip, method = "POST", baseUrl = "/api/chat", routePath = "/conversations/:conversationId/messages", account } = {}) {
  return { ip, method, baseUrl, route: { path: routePath }, account };
}

function invoke(middleware, req) {
  const res = {
    headers: {},
    statusCode: 200,
    body: undefined,
    set(name, value) { this.headers[name] = value; return this; },
    status(code) { this.statusCode = code; return this; },
    json(body) { this.body = body; return this; }
  };
  let nextCalled = false;
  middleware(req, res, () => { nextCalled = true; });
  return { res, nextCalled };
}

test("GET history and POST message routes use independent buckets", () => {
  const ip = uniqueIp();
  const getLimit = rateLimit({ max: 60 });
  const postLimit = rateLimit({ max: 10 });
  const getRequest = makeRequest({ ip, method: "GET" });
  const postRequest = makeRequest({ ip, method: "POST" });

  assert.equal(invoke(postLimit, postRequest).nextCalled, true);
  for (let i = 0; i < 60; i++) assert.equal(invoke(getLimit, getRequest).nextCalled, true);
  const blockedGet = invoke(getLimit, getRequest);
  assert.equal(blockedGet.nextCalled, false);
  assert.equal(blockedGet.res.statusCode, 429);

  const secondPost = invoke(postLimit, postRequest);
  assert.equal(secondPost.nextCalled, true);
  assert.equal(secondPost.res.headers["RateLimit-Remaining"], "8");
});

test("GET is blocked on request 61 at its unchanged limit of 60", () => {
  const middleware = rateLimit({ max: 60 });
  const req = makeRequest({ ip: uniqueIp(), method: "GET" });
  for (let i = 0; i < 60; i++) assert.equal(invoke(middleware, req).nextCalled, true);
  const blocked = invoke(middleware, req);
  assert.equal(blocked.nextCalled, false);
  assert.equal(blocked.res.statusCode, 429);
});

test("POST is blocked on request 11 at its unchanged limit of 10", () => {
  const middleware = rateLimit({ max: 10 });
  const req = makeRequest({ ip: uniqueIp(), method: "POST" });
  for (let i = 0; i < 10; i++) assert.equal(invoke(middleware, req).nextCalled, true);
  const blocked = invoke(middleware, req);
  assert.equal(blocked.nextCalled, false);
  assert.equal(blocked.res.statusCode, 429);
});

test("same-IP accounts share a bucket for the same method and route", () => {
  const middleware = rateLimit({ max: 1 });
  const ip = uniqueIp();
  const firstAccount = invoke(middleware, makeRequest({ ip, account: "account-a" }));
  const secondAccount = invoke(middleware, makeRequest({ ip, account: "account-b" }));
  assert.equal(firstAccount.nextCalled, true);
  assert.equal(secondAccount.nextCalled, false);
  assert.equal(secondAccount.res.statusCode, 429);
});

test("different route patterns have independent buckets", () => {
  const middleware = rateLimit({ max: 1 });
  const ip = uniqueIp();
  const messages = makeRequest({ ip });
  const messageSearch = makeRequest({ ip, routePath: "/conversations/:conversationId/messages/search" });

  assert.equal(invoke(middleware, messages).nextCalled, true);
  assert.equal(invoke(middleware, messageSearch).nextCalled, true);
  const blockedMessages = invoke(middleware, messages);
  assert.equal(blockedMessages.nextCalled, false);
  assert.equal(blockedMessages.res.statusCode, 429);
});

test("rejected requests continue to count toward their bucket", () => {
  const ip = uniqueIp();
  const req = makeRequest({ ip });
  assert.equal(invoke(rateLimit({ max: 1 }), req).nextCalled, true);
  const rejected = invoke(rateLimit({ max: 1 }), req);
  assert.equal(rejected.nextCalled, false);
  assert.equal(rejected.res.statusCode, 429);

  const nextRequest = invoke(rateLimit({ max: 3 }), req);
  assert.equal(nextRequest.nextCalled, true);
  assert.equal(nextRequest.res.headers["RateLimit-Remaining"], "0");
});

test("expired buckets reopen after the configured window", () => {
  const originalNow = Date.now;
  let now = 1_000_000;
  Date.now = () => now;
  try {
    const middleware = rateLimit({ windowMs: 1_000, max: 1 });
    const req = makeRequest({ ip: uniqueIp() });
    assert.equal(invoke(middleware, req).nextCalled, true);
    assert.equal(invoke(middleware, req).res.statusCode, 429);

    now += 1_000;
    const afterExpiry = invoke(middleware, req);
    assert.equal(afterExpiry.nextCalled, true);
    assert.equal(afterExpiry.res.headers["RateLimit-Remaining"], "0");
  } finally {
    Date.now = originalNow;
  }
});
