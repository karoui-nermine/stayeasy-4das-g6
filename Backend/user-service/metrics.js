/** Mesures au format Prometheus, avec les mêmes noms que les services Spring Boot. */
const requests = new Map();

/** Compte chaque requête et sa durée, par méthode et par code de réponse. */
function measure(req, res, next) {
  const start = process.hrtime.bigint();
  res.on('finish', () => {
    if (['/metrics', '/health'].includes(req.path)) return;
    const key = `method="${req.method}",status="${res.statusCode}"`;
    const entry = requests.get(key) || { count: 0, seconds: 0 };
    entry.count += 1;
    entry.seconds += Number(process.hrtime.bigint() - start) / 1e9;
    requests.set(key, entry);
  });
  next();
}

function render() {
  const lines = ['# TYPE http_server_requests_seconds summary'];
  for (const [labels, { count, seconds }] of requests) {
    lines.push(`http_server_requests_seconds_count{${labels}} ${count}`);
    lines.push(`http_server_requests_seconds_sum{${labels}} ${seconds}`);
  }
  lines.push('# TYPE process_resident_memory_bytes gauge', `process_resident_memory_bytes ${process.memoryUsage().rss}`);
  lines.push('# TYPE process_uptime_seconds gauge', `process_uptime_seconds ${process.uptime()}`);
  return `${lines.join('\n')}\n`;
}

module.exports = { measure, render };
