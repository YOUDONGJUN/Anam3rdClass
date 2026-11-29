// 첫 화면을 그리기 전에 테마를 붙인다 (깜빡임 방지). 규칙은 src/lib/theme.ts 와 같다.
// 따로 파일로 두는 까닭: 화면 보안 머리글(CSP)이 HTML 안에 쓴 스크립트를 막는다 (SecurityConfig)
;(function () {
  try {
    var p = JSON.parse(localStorage.getItem('anam3.theme') || '{}')
    var s = localStorage.getItem('anam3.school')
    var known = ['KU', 'YONSEI', 'SKKU', 'SOGANG', 'HANYANG'].indexOf(s) >= 0
    var r = document.documentElement
    var mode = p.mode === 'light' || p.mode === 'dark' ? p.mode : 'system'
    var dark = mode === 'dark' || (mode === 'system' && window.matchMedia('(prefers-color-scheme: dark)').matches)
    r.setAttribute('data-theme', p.color !== 'basic' && known ? 'school' : 'basic')
    r.setAttribute('data-mode', dark ? 'dark' : 'light')
    if (known) r.setAttribute('data-school', s)
  } catch (e) {}
})()
