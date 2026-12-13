module.exports = {
  extends: ['@commitlint/config-conventional'],
  rules: {
    // 允许的 scope:四个页面 + 公共层
    'scope-enum': [
      2,
      'always',
      ['home', 'business', 'membership', 'products', 'common', 'framework', 'assets', 'deps'],
    ],
    'subject-case': [0],
  },
}
