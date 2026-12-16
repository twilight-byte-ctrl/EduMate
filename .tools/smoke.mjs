// 端到端接口冒烟测试：node .tools/smoke.mjs [baseUrl]
const base = process.argv[2] || 'http://127.0.0.1:18080';
const results = [];
async function call(method, path, { token, body, raw } = {}) {
  const headers = {};
  if (token) headers.Authorization = 'Bearer ' + token;
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  const res = await fetch(base + path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) });
  const text = await res.text();
  let json = null;
  try { json = JSON.parse(text); } catch { /* csv or sse */ }
  if (raw) return { status: res.status, text };
  if (!res.ok) throw new Error(`${method} ${path} -> ${res.status} ${text.slice(0, 300)}`);
  if (json && json.code !== 0) throw new Error(`${method} ${path} -> code ${json.code} ${json.message} ${json.errorCode || ''}`);
  return json ? json.data : text;
}
function check(name, fn) {
  return fn().then((v) => { results.push([name, 'OK', v]); })
    .catch((e) => { results.push([name, 'FAIL', e.message]); });
}
async function main() {
  const admin = await call('POST', '/api/auth/login', { body: { username: 'admin', password: 'admin123' } });
  const adminToken = admin.token;
  await check('admin.overview', async () => { const d = await call('GET', '/api/admin/overview', { token: adminToken }); return `users=${d.users} answers=${d.answers} warnings=${d.warnings}`; });
  const users = await call('GET', '/api/admin/users?role=STUDENT&page=1&size=1', { token: adminToken });
  const stu = users.items[0];
  await check('admin.users', async () => `first=${stu.username}/${stu.name} class=${stu.className}`);

  const login = await call('POST', '/api/auth/login', { body: { username: stu.username, password: 'Student@123' } });
  const st = login.token;
  const me = await call('GET', '/api/auth/me', { token: st });
  const studentId = me.studentId;
  await check('student.profile', async () => { const d = await call('GET', `/api/profile/${studentId}`, { token: st }); return `avg=${d.summary.avgMastery} weak=${d.summary.weakCount} groups=${d.groups.length}`; });
  await check('student.path', async () => { const d = await call('GET', '/api/path/today', { token: st }); return `tasks=${d.tasks.length} first=${d.tasks[0] ? d.tasks[0].kpName : '-'}`; });
  await check('student.recommend', async () => { const d = await call('GET', '/api/recommend/exercises?count=5', { token: st }); return `strategy=${d.strategy} cold=${d.coldStart} items=${d.items.length}`; });
  const ex = await call('GET', '/api/exercises?page=1&size=3', { token: st });
  await check('student.exercises', async () => `total=${ex.total} first=${ex.items[0].title}`);
  const first = ex.items[0];
  await check('student.answer', async () => {
    const d = await call('POST', '/api/answers', { token: st, body: { exerciseId: first.id, answer: 'A', durationSec: 40 } });
    return `correct=${d.correct} mastery=${d.mastery ? d.mastery.after : '-'} recs=${(d.recommendations || []).length}`;
  });
  await check('student.mistakes', async () => { const d = await call('GET', '/api/mistakes?page=1&size=3', { token: st }); return `total=${d.total}`; });
  await check('student.qa', async () => { const d = await call('POST', '/api/qa/ask', { token: st, body: { question: '快速排序的时间复杂度是多少？' } }); return `degraded=${d.degraded} latency=${d.latencyMs}ms cites=${d.citations.length}`; });
  await check('student.report', async () => { const d = await call('GET', '/api/reports/weekly', { token: st }); return `answers=${d.summary.answers} rate=${d.summary.correctRate} days=${d.summary.activeDays}`; });
  await check('student.reportSummary', async () => { const d = await call('GET', '/api/reports/student/summary?range=month', { token: st }); return `days=${d.range.days} daily=${d.daily.length}`; });
  await check('student.explain', async () => { const d = await call('GET', `/api/recommend/explain?exerciseId=${first.id}`, { token: st }); return `source=${d.source} score=${d.score}`; });
  await check('student.notifications', async () => { const d = await call('GET', '/api/notifications?page=1&size=5', { token: st }); return `unread=${d.unread} total=${d.total}`; });

  const t = await call('POST', '/api/auth/login', { body: { username: 't_li', password: 'Teacher@123' } });
  const tt = t.token;
  const classes = await call('GET', '/api/teacher/classes', { token: tt });
  await check('teacher.classes', async () => `count=${classes.length} first=${classes[0].name}`);
  const cls = classes[0];
  await check('teacher.dashboard', async () => { const d = await call(`GET`, `/api/teacher/dashboard?classId=${cls.id}`, { token: tt }); return `students=${d.studentCount} avg=${d.avgMastery} median=${d.medianMastery} dist=${d.distribution.length}`; });
  await check('teacher.kps', async () => { const d = await call('GET', `/api/teacher/dashboard/knowledge-points?classId=${cls.id}`, { token: tt }); return `kps=${d.items ? d.items.length : d.knowledgePoints ? d.knowledgePoints.length : '?'}`; });
  await check('teacher.students', async () => {
    const d = await call('GET', `/api/teacher/dashboard/students?classId=${cls.id}`, { token: tt });
    if (!Array.isArray(d.list) || !d.list.length || !(d.total >= d.list.length)) throw new Error('学生分页数据异常');
    return `rows=${d.list.length} total=${d.total}`;
  });
  await check('teacher.warnings', async () => { const d = await call('GET', `/api/teacher/warnings?page=1&size=5`, { token: tt }); return `total=${d.total} first=${d.items[0] ? d.items[0].level : '-'}`; });
  await check('teacher.warningRules', async () => { const d = await call('GET', `/api/teacher/warning-rules?classId=${cls.id}`, { token: tt }); return JSON.stringify(d); });
  const kps = await call('GET', `/api/meta/knowledge-points?courseId=${cls.courseId}`, { token: tt });
  const kp = kps[0];
  await check('teacher.prep', async () => { const d = await call('POST', '/api/teacher/prep/generate', { token: tt, body: { classId: cls.id, kpId: kp.id, count: 5, types: ['SINGLE', 'FILL'] } }); return `draft=${d.draftId} exercises=${d.exercises.length} degraded=${d.degraded}`; });
  await check('teacher.warningExport', async () => { const r = await call('GET', '/api/teacher/warnings/export', { token: tt, raw: true }); return `status=${r.status} bytes=${r.text.length}`; });
  await check('teacher.warningsGenerate', async () => { const d = await call('POST', '/api/teacher/warnings/generate', { token: tt, body: { classId: cls.id } }); return `created=${d.created} skipped=${d.skipped}`; });
  await check('teacher.assignments', async () => { const d = await call('GET', '/api/teacher/assignments', { token: tt }); return `total=${d.total} first=${d.items[0] ? d.items[0].title : '-'}`; });
  await check('teacher.createAssignment', async () => { const d = await call('POST', '/api/teacher/assignments', { token: tt, body: { classId: cls.id, title: '冒烟测试作业', exerciseIds: [first.id] } }); return `id=${d.id}`; });
  await check('admin.kbUpdate', async () => {
    const kb = await call('GET', '/api/admin/knowledge-base?page=1&size=1', { token: adminToken });
    const item = kb.items[0];
    const r = await call('PUT', `/api/admin/knowledge-base/${item.id}`, { token: adminToken, body: { title: item.title } });
    return `id=${item.id} ok=${r}`;
  });
  await check('admin.userUpdate', async () => { const r = await call('PUT', `/api/admin/users/${stu.id}`, { token: adminToken, body: { phone: '13800000000' } }); return `ok=${r}`; });
  await check('ui.root', async () => { const r = await fetch(base + '/'); const t = await r.text(); return `status=${r.status} html=${t.includes('<div id="app"')}`; });

  await check('admin.etl', async () => { const d = await call('POST', '/api/admin/etl/run', { token: adminToken }); return `valid=${d.valid}/${d.total} score=${d.qualityScore}`; });
  await check('admin.dataQuality', async () => { const d = await call('GET', '/api/admin/data-quality', { token: adminToken }); return `batch=${d.batchNo} score=${d.qualityScore}`; });
  await check('admin.models', async () => { const d = await call('GET', '/api/admin/model-versions', { token: adminToken }); return `active=${d.active} items=${(d.items || []).length}`; });
  await check('admin.kb', async () => { const d = await call('GET', '/api/admin/knowledge-base?page=1&size=3', { token: adminToken }); return `total=${d.total}`; });
  await check('admin.audit', async () => { const d = await call('GET', '/api/admin/audit-logs?page=1&size=3', { token: adminToken }); return `total=${d.total}`; });
  await check('admin.exportAnswers', async () => { const r = await call('GET', '/api/admin/export/answers', { token: adminToken, raw: true }); return `status=${r.status} bytes=${r.text.length}`; });
  await check('admin.exportMastery', async () => { const r = await call('GET', '/api/admin/export/mastery', { token: adminToken, raw: true }); return `status=${r.status} bytes=${r.text.length}`; });
  await check('admin.demoStats', async () => { const d = await call('GET', '/api/admin/demo/stats', { token: adminToken }); return JSON.stringify(d); });

  let failed = 0;
  for (const [name, status, detail] of results) {
    if (status !== 'OK') failed++;
    console.log(`${status === 'OK' ? 'PASS' : 'FAIL'}  ${name.padEnd(24)} ${detail}`);
  }
  console.log(`\n${results.length - failed}/${results.length} passed`);
  if (failed) process.exitCode = 1;
}
main().catch((e) => { console.error('FATAL', e.message); process.exitCode = 1; });
