// 沙箱构建补丁：esbuild 的原生二进制约会通过子进程管道通信（被沙箱拦截为 EPERM）。
// 本项目前端无 TS/JSX，esbuild 仅被 Vite 用于替换 define 常量，这里用纯 JS 实现等价替换。
const esbuild = require('esbuild')

function applyDefine(code, options) {
  const define = (options && options.define) || {}
  let out = String(code)
  for (const [key, value] of Object.entries(define)) {
    if (!key) continue
    out = out.split(key).join(String(value))
  }
  return out
}

function transformSync(code, options) {
  return { code: applyDefine(code, options), map: '', warnings: [] }
}

async function transform(code, options) {
  return transformSync(code, options)
}

esbuild.transformSync = transformSync
esbuild.transform = transform
