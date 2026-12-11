// 接口时延测量：登录后对关键端点各采样 5 次，输出中位数
const base = process.argv[2] || 'http://127.0.0.1:18080';

async function post(path, body, token) {
  const r = await fetch(base + path, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: 'Bearer ' + token } : {}) },
    body: JSON.stringify(body)
  });
  return (await r.json()).data;
}
async function get(path, token) {
  const r = await fetch(base + path, { headers: token ? { Authorization: 'Bearer ' + token } : {} });
  return (await r.json()).data;
}

const cases = [];
const st = await post('/api/auth/login', { username: 'CS2401-01', password: 'Student@123', role: 'STUDENT' });
const tt = await post('/api/auth/login', { username: 't_li', password: 'Teacher@123', role: 'TEACHER' });

cases.push(['GET /api/profile/{id} (学生画像)', () => get(`/api/profile/${st.studentId}`, st.token)]);
cases.push(['GET /api/path/today (今日路径)', () => get('/api/path/today', st.token)]);
cases.push(['GET /api/recommend/exercises (推荐)', () => get('/api/recommend/exercises?count=6', st.token)]);
cases.push(['GET /api/exercises (练习列表)', () => get('/api/exercises?page=1&size=10', st.token)]);
cases.push(['GET /api/reports/weekly (周报告)', () => get('/api/reports/weekly', st.token)]);
cases.push(['GET /api/teacher/dashboard (班级看板)', () => get('/api/teacher/dashboard?classId=2', tt.token)]);
cases.push(['GET /api/teacher/warnings (预警列表)', () => get('/api/teacher/warnings?page=1&size=10', tt.token)]);

for (const [name, fn] of cases) {
  const times = [];
  for (let i = 0; i < 5; i++) {
    const t0 = performance.now();
    await fn();
    times.push(performance.now() - t0);
  }
  times.sort((a, b) => a - b);
  console.log(`${name}\tmedian=${times[2].toFixed(1)}ms\tmin=${times[0].toFixed(1)}\tmax=${times[4].toFixed(1)}`);
}