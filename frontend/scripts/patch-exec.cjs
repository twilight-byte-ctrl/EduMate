// 沙箱环境兼容补丁：拦截 Vite 在 Windows 上探测网络映射盘时调用的 `net use`。
// DSH 沙箱禁止子进程管道通信，child_process.exec 会抛 EPERM，导致 Vite 构建失败。
const childProcess = require('node:child_process')

const originalExec = childProcess.exec

childProcess.exec = function patchedExec(command, options, callback) {
  const cb = typeof options === 'function' ? options : callback
  if (typeof cb === 'function') {
    process.nextTick(() => cb(new Error('exec disabled by sandbox patch'), '', ''))
  }
  return {
    pid: 0,
    kill() {},
    on() {
      return this
    },
    once() {
      return this
    },
    removeListener() {
      return this
    }
  }
}

childProcess.exec.__original = originalExec