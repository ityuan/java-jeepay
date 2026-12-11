const { test } = require('node:test')
const assert = require('node:assert/strict')
const fs = require('node:fs')
const path = require('node:path')
const { createRequire } = require('node:module')
// 用当前应用的依赖运行同一套回归测试，避免 shared 再安装一套 Vue。
const appRequire = createRequire(path.resolve('package.json'))
const Vue = appRequire('vue')
const ts = appRequire('typescript')
const { parse, compileScript } = appRequire('@vue/compiler-sfc')
const routerApi = appRequire('vue-router')
test('当前平台及共享模板不再使用 Vue 2 的 a-icon 组件', () => {
  const { parse: parseTemplate } = appRequire('@vue/compiler-dom')
  const legacy = []
  function walk(dir) {
    for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
      const file = path.join(dir, entry.name)
      if (entry.isDirectory()) walk(file)
      else if (file.endsWith('.vue')) {
        const { descriptor } = parse(fs.readFileSync(file, 'utf8'))
        if (!descriptor.template) continue
        function visit(node) {
          if (node.type === 1 && node.tag === 'a-icon') legacy.push(file)
          for (const child of node.children || []) visit(child)
        }
        visit(parseTemplate(descriptor.template.content))
      }
    }
  }
  walk(path.resolve('src'))
  walk(path.join(__dirname, '../components'))
  assert.deepEqual(legacy, [])
})
const transpile = source => ts.transpileModule(source, {
  compilerOptions: { target: ts.ScriptTarget.ES2020, module: ts.ModuleKind.CommonJS, esModuleInterop: true },
}).outputText
const evaluate = (source, dependencies) => {
  const mod = { exports: {} }
  new Function('require', 'module', 'exports', transpile(source))(name => {
    if (!(name in dependencies)) throw Error(`Unexpected dependency: ${name}`)
    return dependencies[name]
  }, mod, mod.exports)
  return mod.exports
}
const huifupayOptions = evaluate(fs.readFileSync(path.join(__dirname, '../utils/huifupayOptions.ts'), 'utf8'), {
  '../data/huifupay-mcc.json': JSON.parse(fs.readFileSync(path.join(__dirname, '../data/huifupay-mcc.json'), 'utf8')),
  '../data/huifupay-at-mcc.json': JSON.parse(fs.readFileSync(path.join(__dirname, '../data/huifupay-at-mcc.json'), 'utf8')),
})
const huifupayAreas = evaluate(fs.readFileSync(path.join(__dirname, '../utils/huifupayAreas.ts'), 'utf8'), {
  '../data/huifupay-area.json': JSON.parse(fs.readFileSync(path.join(__dirname, '../data/huifupay-area.json'), 'utf8')),
})
const huifupayBranches = evaluate(fs.readFileSync(path.join(__dirname, '../utils/huifupayBranches.ts'), 'utf8'), {
  '../data/huifupay-bank-branches.json?url': '/branches.json',
})
const publishedForm = JSON.parse(fs.readFileSync(path.join(__dirname, '../../../jeepay/docs/channel/huifupay/applyment-form.json'), 'utf8'))
const huifupayStructured = evaluate(fs.readFileSync(path.join(__dirname, '../utils/huifupayStructured.ts'), 'utf8'), {
  './huifupayOptions': huifupayOptions,
})
const huifupayWechatFeeRules = evaluate(fs.readFileSync(path.join(__dirname, '../utils/huifupayWechatFeeRules.ts'), 'utf8'), {
  './huifupayStructured': huifupayStructured,
  '../data/huifupay-wechat-fee-rules.json': JSON.parse(fs.readFileSync(path.join(__dirname, '../data/huifupay-wechat-fee-rules.json'), 'utf8')),
})
const huifupayBusiness = evaluate(fs.readFileSync(path.join(__dirname, '../utils/huifupayBusiness.ts'), 'utf8'), { './huifupayStructured': huifupayStructured, './huifupayWechatFeeRules': huifupayWechatFeeRules })

const huifupayRealName = evaluate(fs.readFileSync(path.join(__dirname, '../utils/huifupayRealName.ts'), 'utf8'), {})
test('独立实名提示区分自动申请、审核通过与授权，按渠道展示后续操作', () => {
  assert.match(huifupayRealName.realNameHint({ supported: true, autoApply: 'N', state: 'NOT_CHECKED', canApply: false }), /先查询/)
  assert.match(huifupayRealName.realNameHint({ supported: true, autoApply: 'Y', state: 'AUTO_PENDING', canApply: false }), /先查询/)
  assert.match(huifupayRealName.realNameHint({ supported: true, autoApply: 'N', state: 'NOT_APPLIED', canApply: true }), /提交实名认证/)
  assert.match(huifupayRealName.realNameHint({ supported: true, autoApply: 'Y', state: 'REJECTED', canApply: true }), /补正/)
  assert.match(huifupayRealName.realNameHint({ supported: true, state: 'PASSED', authorizeState: '0' }), /不等于授权/)
  assert.match(huifupayRealName.realNameHint({ supported: true, state: 'PASSED', authorizeState: 'AUTHORIZED' }), /均已确认/)
  assert.equal(huifupayRealName.realNameSceneLabel('WX', '01'), '标准费率线上')
  assert.equal(huifupayRealName.realNameReason('[{"fail_param":"cert_number","fail_reason":"资料需补正"}]'), 'cert_number：资料需补正')
})
test('实名面板只手动提交、使用独立 API 和版本，重复点击不会创建多个申请', async () => {
  const { descriptor } = parse(fs.readFileSync(path.join(__dirname, '../components/applyment/RealNamePanel.vue'), 'utf8'))
  const component = evaluate(compileScript(descriptor, { id: 'realname-panel-test' }).content, { vue: Vue, './ApplymentFields.vue': { render: () => null }, './ApplymentReadOnlyForm.vue': { render: () => null }, './BusinessApplymentForm.vue': { render: () => null }, '../../utils/huifupayBusiness': huifupayBusiness, '../../utils/huifupayRealName': huifupayRealName }).default
  component.render = () => null
  const node = type => ({ type, children: [] })
  const renderer = Vue.createRenderer({ createElement: node, createText: node, createComment: node, setText() {}, setElementText() {}, patchProp() {}, insert(n, p) { p.children.push(n) }, remove() {}, parentNode: () => null, nextSibling: () => null })
  const record = { id: 7, channel: 'WX', payScene: '01', version: 3, autoApply: 'N', state: 'NOT_APPLIED', supported: true, canApply: true }
  const actions = []; let release
  const api = { realNames: async () => ({ records: [record], schema: { WX: [] } }), realNameForm: async () => ({ name: '测试联系人' }), realNameAction: async (...args) => { actions.push(args); return new Promise(resolve => { release = resolve }) } }
  const app = renderer.createApp(component, { applicationId: 12, api, canEdit: true, canQuery: true })
  app.mount(node('root'))
  try {
    await new Promise(resolve => setImmediate(resolve)); await Vue.nextTick()
    const state = app._instance.setupState
    assert.equal(actions.length, 0)
    await state.edit(record); assert.equal(state.parameters.name, '测试联系人')
    const first = state.submit(); const duplicate = state.submit()
    assert.equal(actions.length, 1); assert.deepEqual(actions[0], [12, 7, 'apply', { version: 3, parameters: { name: '测试联系人' } }])
    release({ records: [{ ...record, state: 'SUBMITTED', version: 4, canApply: false }], schema: { WX: [] } })
    await first; await duplicate; assert.equal(state.selected, null); assert.equal(state.records[0].state, 'SUBMITTED')
    await state.edit({ ...record, autoApply: 'Y', canApply: false }); assert.equal(state.selected, null)
  } finally { app.unmount() }
})
const huifupayRequiredFields = evaluate(fs.readFileSync(path.join(__dirname, '../utils/huifupayRequiredFields.ts'), 'utf8'), {})
const huifupayEnums = evaluate(fs.readFileSync(path.join(__dirname, '../utils/huifupayEnums.ts'), 'utf8'), {
  '../data/huifupay-common-codes.json': JSON.parse(fs.readFileSync(path.join(__dirname, '../data/huifupay-common-codes.json'), 'utf8')),
})
const huifupayMaterials = evaluate(fs.readFileSync(path.join(__dirname, '../utils/huifupayMaterials.ts'), 'utf8'), {})
const { createConsoleRouter } = evaluate(fs.readFileSync(path.join(__dirname, '../router/createConsoleRouter.ts'), 'utf8'), {
  'vue-router': { ...routerApi, createWebHistory: routerApi.createMemoryHistory },
  nprogress: { configure() {}, start() {}, done() {} },
})
const { prepareResizableColumns } = evaluate(fs.readFileSync(path.join(__dirname, '../utils/tableColumns.ts'), 'utf8'), {})
const { toColorInputValue } = evaluate(fs.readFileSync(path.join(__dirname, '../utils/color.ts'), 'utf8'), {
  '@ctrl/tinycolor': appRequire('@ctrl/tinycolor'),
})
test('原生颜色控件兼容命名颜色、简写和 RGB，显示转换不改写数据', () => {
  for (const value of ['red', '#f00', '#FF0000', 'rgb(255, 0, 0)']) {
    assert.equal(toColorInputValue(value), '#ff0000')
  }
  for (const value of ['', null, undefined, 'invalid']) {
    assert.equal(toColorInputValue(value), '#000000')
  }
  const model = Vue.reactive({ bgColor: 'red' })
  const input = Vue.computed({ get: () => toColorInputValue(model.bgColor), set: value => { model.bgColor = value } })
  assert.equal(input.value, '#ff0000')
  assert.equal(model.bgColor, 'red')
  input.value = '#123456'
  assert.equal(model.bgColor, '#123456')
})
test('拖拽列将像素字符串转为数字，保留百分比及自动宽度布局', () => {
  const columns = [
    { width: '260px' }, { width: ' 130.5px ' }, { width: '200' }, { width: 180 },
    { width: '25%' }, { width: 'auto' }, {}, { width: NaN },
    { children: [{ width: '90px' }] },
  ]
  prepareResizableColumns(columns, true)
  assert.deepEqual(columns.slice(0, 4).map(c => c.width), [260, 130.5, 200, 180])
  assert(columns.slice(0, 4).every(c => c.resizable))
  assert.equal(columns[4].width, '25%')
  assert.equal(columns[5].width, 'auto')
  assert(columns.slice(4).every(c => !c.resizable))
  assert.equal(columns[8].children[0].width, 90)
  assert.equal(columns[8].children[0].resizable, true)
  prepareResizableColumns(columns, false)
  assert(columns.every(c => !c.resizable))
  assert.equal(columns[8].children[0].resizable, false)
  prepareResizableColumns(columns, true)
  assert.equal(columns[0].resizable, true)
})
function createCase({ token = 'test', cached = false, fail = false } = {}) {
  let fetches = 0
  const store = {
    userInfo: { sysUserId: cached ? '1' : '' },
    async refUserInfo() { fetches++; if (fail) throw Error('fetch failure'); this.userInfo.sysUserId = '1' },
  }
  const router = createConsoleRouter({
    loginComponent: {}, loadNotFound: async () => ({}), useUserStore: () => store,
    storage: { getToken: () => token, cleanToken: () => { token = '' } },
    generateRoutes: async () => [{ path: '/', component: {}, redirect: '/main', children: [{ path: '/main', component: {} }, { path: '/orders', component: {} }] }],
  })
  return { router, login() { token = 'test' }, fetches: () => fetches, token: () => token }
}
test('首次登录注册路由并进入首页，未登录保留原始目标地址', async () => {
  const c = createCase({ token: '' })
  await c.router.push('/orders?p=1#row')
  assert.equal(c.router.currentRoute.value.path, '/login')
  assert.equal(c.router.currentRoute.value.query.redirect, '/orders?p=1#row')
  c.login(); await c.router.push('/')
  assert.equal(c.router.currentRoute.value.path, '/main')
})
test('刷新保留参数和锚点；缓存用户仍注册路由', async () => {
  for (const cached of [false, true]) {
    const c = createCase({ cached }); await c.router.push('/orders?p=1#row')
    assert.equal(c.router.currentRoute.value.fullPath, '/orders?p=1#row')
    assert.equal(c.fetches(), cached ? 0 : 1)
    await c.router.push('/unknown')
    assert.equal(c.router.currentRoute.value.name, 'not-found')
  }
})
test('用户信息失败时清理 token 并结束导航', async () => {
  const c = createCase({ fail: true }); await c.router.push('/orders')
  assert.equal(c.router.currentRoute.value.path, '/login'); assert.equal(c.token(), '')
})
test('桌面及抽屉菜单通过事件同步父状态，不修改只读 props', async () => {
  const { descriptor } = parse(fs.readFileSync(path.join(__dirname, '../components/JeepayLayout/JeepayLayout.vue'), 'utf8'))
  const component = evaluate(compileScript(descriptor, { id: 'shared-menu-test', inlineTemplate: true }).content, {
    vue: Vue, 'vue-router': { useRouter: () => ({ push() {} }) },
    './SubMenu.vue': { render: () => null }, '../../utils/throttle': { debounce: f => f },
  }).default
  const { h, reactive, nextTick, createRenderer, defineComponent } = Vue
  const Wrapper = defineComponent({ setup(_, { slots }) { return () => h('wrapper', null, slots.default?.()) } })
  const node = type => ({ type, children: [], parent: null })
  const renderer = createRenderer({
    createElement: node, createText: node, createComment: node, setText() {}, setElementText() {}, patchProp() {},
    insert(n, p, anchor) { if (n.parent) { const i = n.parent.children.indexOf(n); if (i >= 0) n.parent.children.splice(i, 1) } n.parent = p; const i = anchor ? p.children.indexOf(anchor) : -1; if (i < 0) p.children.push(n); else p.children.splice(i, 0, n) },
    remove(n) { if (n.parent) { const i = n.parent.children.indexOf(n); if (i >= 0) n.parent.children.splice(i, 1) } },
    parentNode: n => n.parent, nextSibling: n => n.parent?.children[n.parent.children.indexOf(n) + 1] || null,
  })
  const previousWindow = global.window
  global.window = { innerWidth: 1200, addEventListener() {}, removeEventListener() {} }
  try {
    for (const variant of ['manager', 'merchant']) {
      const menus = [], warnings = [], original = Object.freeze([])
      const state = reactive({ openKeys: original, selectedKeys: original })
      const Menu = defineComponent({ props: ['openKeys', 'selectedKeys'], emits: ['update:openKeys', 'update:selectedKeys'], setup(props, { emit, slots }) { menus.push({ props, emit }); return () => h('menu', null, slots.default?.()) } })
      const app = renderer.createApp({ render: () => h(component, { variant, openKeys: state.openKeys, selectedKeys: state.selectedKeys, 'onUpdate:openKeys': v => { state.openKeys = v }, 'onUpdate:selectedKeys': v => { state.selectedKeys = v } }) })
      app.config.warnHandler = warning => warnings.push(warning)
      app.component('AMenu', Menu)
      for (const name of ['ALayout', 'ALayoutSider', 'ADrawer', 'ALayoutHeader', 'ALayoutContent', 'AMenuItem']) app.component(name, Wrapper)
      app.mount(node('root'))
      try {
        assert.equal(menus.length, 2)
        for (const menu of menus) {
          menu.emit('update:openKeys', ['/merchant']); menu.emit('update:selectedKeys', ['/orders']); await nextTick()
          for (const m of menus) { assert.deepEqual(m.props.openKeys, ['/merchant']); assert.deepEqual(m.props.selectedKeys, ['/orders']) }
          menu.emit('update:openKeys', []); await nextTick(); assert.deepEqual(state.openKeys, [])
        }
        assert.deepEqual(original, []); assert.deepEqual(warnings, [])
      } finally { app.unmount() }
    }
  } finally { global.window = previousWindow }
})

test('应用列表链接通过 query 传 appId，导航和刷新均保留指定应用', async () => {
  const { selectAppId } = evaluate(fs.readFileSync(path.join(__dirname, '../utils/appSelection.ts'), 'utf8'), {})
  const { parse: parseTemplate } = appRequire('@vue/compiler-dom')
  const source = fs.readFileSync(path.join(__dirname, '../../jeepay-ui-merchant/src/views/mchApp/List.vue'), 'utf8')
  const { descriptor } = parse(source)
  const links = []
  function visit(node) {
    if (node.type === 1 && node.tag === 'router-link') {
      const prop = node.props.find(p => p.type === 7 && p.name === 'bind' && p.arg?.content === 'to')
      if (prop) links.push(new Function('record', 'return (' + prop.exp.content + ')')({ appId: 'app-second' }))
    }
    for (const child of node.children || []) visit(child)
  }
  visit(parseTemplate(descriptor.template.content))
  assert.equal(links.length, 3)
  const routes = [
    { name: 'ENT_MCH_APPLYMENT', path: '/applyments', component: {} },
    { name: 'ENT_MCH_PAY_TEST', path: '/paytest', component: {} },
    { name: 'ENT_MCH_TRANSFER', path: '/doTransfer', component: {} },
  ]
  const apps = [{ appId: 'app-first' }, { appId: 'app-second' }]
  const warnings = [], originalWarn = console.warn
  console.warn = (...args) => warnings.push(args.join(' '))
  try {
    for (const target of links) {
      const router = routerApi.createRouter({ history: routerApi.createMemoryHistory(), routes })
      await router.push(target)
      assert.equal(router.currentRoute.value.query.appId, 'app-second')
      assert.equal(selectAppId(apps, router.currentRoute.value.query.appId), 'app-second')
      const fresh = routerApi.createRouter({ history: routerApi.createMemoryHistory(), routes })
      await fresh.push(router.currentRoute.value.fullPath)
      assert.equal(selectAppId(apps, fresh.currentRoute.value.query.appId), 'app-second')
    }
    assert.deepEqual(warnings, [])
  } finally { console.warn = originalWarn }
  for (const requested of [undefined, null, 'unknown-app', ['app-second']]) {
    assert.equal(selectAppId(apps, requested), 'app-first')
  }
  assert.equal(selectAppId([], 'app-second'), '')
})

test('商户参数定义兼容两种 API 返回，并拒绝空定义和非法 JSON', () => {
  const { getMerchantParamDefinitions } = evaluate(fs.readFileSync(path.join(__dirname, '../utils/payConfigSchema.ts'), 'utf8'), {})
  const fields = [{ name: 'huifuId', type: 'text', verify: 'required' }], json = JSON.stringify(fields)
  for (const record of [
    { mchType: 2, mchParams: json, normalMchParams: null, isvsubMchParams: null },
    { mchType: 2, isvsubMchParams: json }, { mchType: '1', normalMchParams: json }, { mchParams: fields },
  ]) assert.deepEqual(getMerchantParamDefinitions(record), fields)
  for (const record of [{ mchParams: null, isvsubMchParams: json }, { mchParams: 'invalid' }, { mchParams: '{}' }]) {
    assert.throws(() => getMerchantParamDefinitions(record))
  }
})

test('斗拱参数表单按真实接口结构加载字段和已保存值并打开', async () => {
  const schema = evaluate(fs.readFileSync(path.join(__dirname, '../utils/payConfigSchema.ts'), 'utf8'), {})
  const sql = fs.readFileSync(path.join(__dirname, '../../../jeepay/docs/sql/init.sql'), 'utf8')
  const definitions = [...sql.matchAll(/'(\[\{[^\n]+\}\])'/g)].map(m => JSON.parse(m[1])).find(fields => fields.some(f => f.name === 'huifuId'))
  assert(definitions)
  for (const platform of ['manager', 'merchant']) {
    const file = path.join(__dirname, '../../jeepay-ui-' + platform + '/src/views/mchApp/MchPayConfigAddOrEdit.vue')
    const { descriptor } = parse(fs.readFileSync(file, 'utf8'))
    const messages = []
    const component = evaluate(compileScript(descriptor, { id: 'config-check' }).content, {
      vue: Vue,
      '@/api/manage': { API_URL_MCH_PAYCONFIGS_LIST: '/configs', req: {}, upload: { cert: '/cert' }, getMchPayConfigUnique: async () => ({ infoId: 'APP1', ifCode: 'huifupay', ifParams: '{"huifuId":"existing-id"}' }) },
      '@shared/utils/payConfigSchema': schema,
    }).default
    component.render = () => null
    const node = type => ({ type, children: [] })
    const renderer = Vue.createRenderer({ createElement: node, createText: node, createComment: node, setText() {}, setElementText() {}, patchProp() {}, insert(n, p) { p.children.push(n) }, remove() {}, parentNode: () => null, nextSibling: () => null })
    const app = renderer.createApp(component)
    app.config.globalProperties.$infoBox = { message: { error: value => messages.push(value) } }
    const vm = app.mount(node('root'))
    try {
      const record = { mchType: 2, ifCode: 'huifupay', ifConfigState: 1, normalMchParams: null, isvsubMchParams: null }
      record[platform === 'merchant' ? 'mchParams' : 'isvsubMchParams'] = JSON.stringify(definitions)
      vm.show('APP1', record)
      await Promise.resolve(); await Vue.nextTick()
      const state = app._instance.setupState.vdata
      assert.equal(state.open, true)
      assert.equal(state.ifParams.huifuId, 'existing-id')
      assert.deepEqual(state.mchParams.map(f => f.name), definitions.map(f => f.name))
      assert.equal(state.ifParamsRules.huifuId[0].required, true)
      assert(state.mchParams.some(f => f.name === 'terminalDeviceData' && f.type === 'textarea'))
      assert.deepEqual(messages, [])
    } finally { app.unmount() }
  }
})


test('进件公共 API 使用宿主登录请求，并拒绝把错误响应当作材料图片', async () => {
  const { createApplymentApi } = evaluate(fs.readFileSync(path.join(__dirname, '../utils/createApplymentApi.ts'), 'utf8'), {})
  const calls = []
  const api = createApplymentApi({ request: async (...args) => { calls.push(args); return { data: new Blob(['error'], { type: 'application/json' }) } } }, '/api/mch/applyments')
  await api.action(7, 'submit', { version: 2 })
  assert.deepEqual(calls[0][0], { url: '/api/mch/applyments/7/submit', method: 'POST', data: { version: 2 } })
  await assert.rejects(() => api.material(7, 9), /材料预览失败/)
  assert.equal(calls[1][0].responseType, 'blob')
  assert.equal(calls[1][1], false)
})

test('进件共享页面保持应用关联、版本及失败恢复，重复点击不重复调度', async () => {
  const { descriptor } = parse(fs.readFileSync(path.join(__dirname, '../components/applyment/ApplymentPage.vue'), 'utf8'))
  const component = evaluate(compileScript(descriptor, { id: 'applyment-page-test' }).content, {
    vue: Vue, '../IdentitySelect/IdentitySelect.vue': { render: () => null }, './ApplymentChannelCard.vue': { render: () => null }, './GroupedApplymentForm.vue': { render: () => null }, './RealNamePanel.vue': { render: () => null }, './ApplymentChannelStatus.vue': { render: () => null }, '../../utils/huifupayRealName': huifupayRealName, './ApplymentFields.vue': { render: () => null }, './ApplymentReadOnlyForm.vue': { render: () => null }, './BusinessApplymentForm.vue': { render: () => null }, '../../utils/huifupayBusiness': huifupayBusiness, '../../utils/huifupayRequiredFields': huifupayRequiredFields,
    '../JeepayTable/JeepayTable.vue': { render: () => null },
    '../JeepayTable/JeepayTableColumns.vue': { render: () => null },
  }).default
  component.render = () => null
  const node = type => ({ type, children: [] })
  const renderer = Vue.createRenderer({ createElement: node, createText: node, createComment: node, setText() {}, setElementText() {}, patchProp() {}, insert(n, p) { p.children.push(n) }, remove() {}, parentNode: () => null, nextSibling: () => null })
  const oldWindow = global.window
  global.window = { addEventListener() {}, removeEventListener() {}, confirm: () => true }
  try {
    for (const manager of [true, false]) {
      const actions = [], saves = []
      let release
      const api = {
        schema: async () => ({ version: 'test-v1', ENT: [] }),
        list: async () => ({ records: [], total: 0 }), apps: async () => [{ appId: 'APP2', appName: '应用二', mchNo: 'M1', isvNo: 'I1' }],
        channels: async () => [{ ifCode: 'huifupay', ifName: '汇付斗拱', available: true }],
        create: async data => { saves.push(data); return { id: 9, appId: 'APP2', version: 1, basicState: 'DRAFT' } },
        action: async (...args) => { actions.push(args); return await new Promise(resolve => { release = resolve }) },
      }
      const app = renderer.createApp(component, { api, manager, initialAppId: 'APP2', canAccess: () => true })
      app.mount(node('root'))
      try {
        await new Promise(resolve => setImmediate(resolve)); await Vue.nextTick()
        const state = app._instance.setupState
        const calls = []
        state.infoTable = { refTable: async reset => { calls.push(reset); return state.reqTableDataFunc({ pageNumber: reset ? 1 : 2, pageSize: 20, ...state.searchData }) } }
        const searches = []
        api.list = async params => { searches.push(params); return { records: [], total: 0 } }
        state.searchData.appId = 'APP2'; state.searchData.mchNo = manager ? 'M1' : ''
        await state.load(1); assert.equal(calls[0], true); assert.equal(searches[0].appId, 'APP2'); assert.equal(searches[0].pageSize, 20)
        await state.load(); assert.equal(calls[1], false); assert.equal(searches[1].pageNumber, 2)
        await state.resetSearch(); assert.equal(state.searchData.appId, ''); assert.equal(state.searchData.mchNo, ''); assert.equal(calls[2], true)
        await state.create(); assert.equal(state.form.appId, 'APP2'); assert.equal(state.wizardStep, state.channelStep); state.chooseChannel(state.channels[0]); await state.nextStep(); assert.equal(state.wizardStep, state.formStep); state.form.basic = { reg_name: '应清空的资料' }; state.appChanged(); assert.deepEqual(state.form.basic, {}); assert.equal(state.form.ifCode, ''); state.chooseChannel(state.channels[0] || { ifCode: 'huifupay', available: true }); state.schema = await api.schema()
        await state.save(); assert.equal(saves[0].appId, 'APP2'); assert.equal(saves[0].schemaVersion, 'test-v1'); assert.equal(saves[0].autoOpenBusiness, true)
        const first = state.action('submit'); const second = state.action('submit')
        assert.equal(actions.length, 1); assert.deepEqual(actions[0], [9, 'submit', { version: 1 }])
        release({ id: 9, appId: 'APP2', version: 2, basicState: 'QUEUED' })
        await first; await second; assert.equal(state.detail.version, 2)
        api.action = async () => { throw { msg: '记录已更新' } }
        await state.action('query'); assert.equal(state.error, '记录已更新'); assert.equal(state.busy, false)
      } finally { app.unmount() }
    }
  } finally { global.window = oldWindow }
})

test('进件字段绑定嵌套表单，提交必填不阻止空资料草稿，输入通过事件更新', async () => {
  const { descriptor } = parse(fs.readFileSync(path.join(__dirname, '../components/applyment/ApplymentFields.vue'), 'utf8'))
  const component = evaluate(compileScript(descriptor, { id: 'applyment-fields-test', inlineTemplate: true }).content, {
    vue: Vue, '../../utils/huifupayMaterials': huifupayMaterials, '../../utils/huifupayEnums': huifupayEnums, './SettlementCard.vue': { render: () => null }, './StructuredField.vue': { render: () => null }, './FlatBusinessField.vue': { render: () => null }, './BranchSelect.vue': { render: () => null }, '../../utils/huifupayBranches': huifupayBranches, '../../utils/huifupayStructured': huifupayStructured, './MaterialImage.vue': { render: () => null }, '../../utils/huifupayOptions': huifupayOptions, './AreaSelect.vue': { render: () => null }, '../../utils/huifupayAreas': huifupayAreas,
  }).default
  const node = type => ({ type, children: [], parent: null })
  const renderer = Vue.createRenderer({ createElement: node, createText: node, createComment: node, setText() {}, setElementText() {}, patchProp() {}, insert(n, p) { p.children.push(n); n.parent = p }, remove() {}, parentNode: n => n.parent, nextSibling: () => null })
  const Wrapper = Vue.defineComponent({ setup(_, { slots }) { return () => Vue.h('wrapper', null, slots.default?.()) } })
  for (const section of ['basic', 'business']) {
    let formProps, inputEmit, updated
    const Item = Vue.defineComponent({ props: ['name', 'required'], setup(props, { slots }) { formProps = props; return () => Vue.h('item', null, slots.default?.()) } })
    const Input = Vue.defineComponent({ props: ['value'], emits: ['update:value'], setup(_, { emit }) { inputEmit = emit; return () => Vue.h('input') } })
    const original = Object.freeze({ reg_name: '' })
    const app = renderer.createApp(component, { fields: [{ name: 'reg_name', label: '商户名称', required: true, kind: 'text', maxLength: 64 }], section, modelValue: original, uploadMaterial() {}, 'onUpdate:modelValue': value => { updated = value } })
    app.component('ARow', Wrapper); app.component('ACol', Wrapper); app.component('AFormItem', Item); app.component('AInput', Input); app.component('AFormItemRest', appRequire('ant-design-vue/lib/form/FormItemContext').default)
    for (const name of ['AInputPassword', 'ASpace', 'AButton', 'AUpload', 'ATypographyText', 'ATypographyParagraph', 'ASelect', 'ATextarea', 'ADatePicker']) app.component(name, Wrapper)
    app.mount(node('root'))
    try {
      assert.deepEqual(formProps.name, [section, 'reg_name']); assert.equal(formProps.required, undefined)
      inputEmit('update:value', '测试商户'); await Vue.nextTick(); assert.equal(updated.reg_name, '测试商户'); assert.equal(original.reg_name, '')
    } finally { app.unmount() }
  }
})

test('材料辅助控件通过真实 Ant Design FormItemRest 隔离，上传仍更新材料字段', async () => {
  const { useProvideFormItemContext, useInjectFormItemContext, default: FormItemRest } = appRequire('ant-design-vue/lib/form/FormItemContext')
  const { descriptor } = parse(fs.readFileSync(path.join(__dirname, '../components/applyment/ApplymentFields.vue'), 'utf8'))
  const component = evaluate(compileScript(descriptor, { id: 'applyment-material-form-test', inlineTemplate: true }).content, {
    vue: Vue, '../../utils/huifupayMaterials': huifupayMaterials, '../../utils/huifupayEnums': huifupayEnums, './SettlementCard.vue': { render: () => null }, './StructuredField.vue': { render: () => null }, './FlatBusinessField.vue': { render: () => null }, './BranchSelect.vue': { render: () => null }, '../../utils/huifupayBranches': huifupayBranches, '../../utils/huifupayStructured': huifupayStructured, './MaterialImage.vue': { render: () => null }, '../../utils/huifupayOptions': huifupayOptions, './AreaSelect.vue': { render: () => null }, '../../utils/huifupayAreas': huifupayAreas,
  }).default
  const node = type => ({ type, children: [], parent: null })
  const renderer = Vue.createRenderer({ createElement: node, createText: node, createComment: node, setText() {}, setElementText() {}, patchProp() {}, insert(n, p) { p.children.push(n); n.parent = p }, remove() {}, parentNode: n => n.parent, nextSibling: () => null })
  const Wrapper = Vue.defineComponent({ setup(_, { slots }) { return () => Vue.h('wrapper', null, slots.default?.()) } })
  const inputs = [], calls = [], warnings = [], errors = []
  let beforeUpload, updated
  const Item = Vue.defineComponent({ name: 'AFormItem', setup(_, { slots }) {
    useProvideFormItemContext({ id: Vue.computed(() => undefined), onFieldBlur() {}, onFieldChange() {}, clearValidate() {} })
    return () => Vue.h('item', null, slots.default?.())
  } })
  const Input = Vue.defineComponent({ name: 'AInput', props: { value: null, readonly: Boolean }, emits: ['update:value'], setup(props, { emit }) {
    useInjectFormItemContext(); inputs.push({ props, emit }); return () => Vue.h('input')
  } })
  const Upload = Vue.defineComponent({ name: 'AUpload', props: ['beforeUpload'], setup(props, { slots }) {
    useInjectFormItemContext(); beforeUpload = props.beforeUpload; return () => Vue.h('upload', null, slots.default?.())
  } })
  const original = Object.freeze({ license_pic: '' })
  const app = renderer.createApp(component, {
    fields: [{ name: 'license_pic', label: '证照图片', kind: 'material', description: '文件类型：F07' }],
    modelValue: original, applicationId: 7,
    uploadMaterial: async (...args) => { calls.push(args); return { value: 'material:9' } },
    'onUpdate:modelValue': value => { updated = value }, onError: value => errors.push(value),
  })
  app.component('ARow', Wrapper); app.component('ACol', Wrapper); app.component('ASpace', Wrapper); app.component('AButton', Wrapper)
  app.component('AFormItem', Item); app.component('AInput', Input); app.component('AUpload', Upload); app.component('AFormItemRest', FormItemRest)
  for (const name of ['AInputPassword', 'ATypographyText', 'ATypographyParagraph', 'ASelect', 'ATextarea', 'ADatePicker']) app.component(name, Wrapper)
  const oldWarn = console.warn, oldError = console.error
  console.warn = (...args) => warnings.push(args.join(' ')); console.error = (...args) => warnings.push(args.join(' '))
  try {
    const control = renderer.createApp({ render: () => Vue.h(Item, null, { default: () => [Vue.h(Input), Vue.h(Input), Vue.h(Upload)] }) })
    control.mount(node('control')); await Vue.nextTick()
    assert(warnings.some(message => message.includes('FormItem can only collect one field item')))
    control.unmount(); await Vue.nextTick(); warnings.length = 0; inputs.length = 0
    app.mount(node('root')); await Vue.nextTick()
    assert.equal(inputs.length, 1); assert.equal(inputs[0].props.readonly, true)
    assert.equal(original.license_pic, '')
    const file = { name: 'license.png', size: 128 }
    assert.equal(await beforeUpload(file), false); await Vue.nextTick()
    assert.deepEqual(calls, [[7, 'F07', file]]); assert.equal(updated.license_pic, 'material:9')
    assert.deepEqual(errors, []); assert.deepEqual(warnings, [])
  } finally { app.unmount(); console.warn = oldWarn; console.error = oldError }
})


test('汇付 MCC 字典支持名称、编码和分类搜索，保留编码前导零', () => {
  const { huifupayMccOptions: options, filterHuifupayMcc: filter } = huifupayOptions
  assert.equal(options.length, 444)
  assert.equal(new Set(options.map(option => option.value)).size, options.length)
  const veterinary = options.find(option => option.value === '0742')
  assert(veterinary); assert.equal(veterinary.label, '兽医服务（0742）')
  for (const query of ['兽医', '0742', ' 074 ', '维修及其他专业服务']) assert.equal(filter(query, veterinary), true)
  assert.equal(filter('不存在的行业zzzz', veterinary), false)
  assert.equal(filter('', veterinary), true)
  assert(options.every(option => typeof option.value === 'string' && option.label.includes(option.value)))
})

test('支付宝和微信业务 MCC 使用 AT 字典，支持分类搜索并保留历史编码', () => {
  const { huifupayAtMccOptions: options } = huifupayOptions
  assert.equal(options.length, 365)
  assert.equal(new Set(options.map(option => option.value)).size, 365)
  const veterinary = options.find(option => option.value === '0742')
  assert.equal(veterinary.label, '兽医服务（0742）')
  for (const query of ['兽医', '0742', '商业及生活服务', '承包商', 's_s01_0742', '兽医 0742']) {
    assert.equal(huifupayEnums.filterEnumOption(query, veterinary), true)
  }
  assert.equal(huifupayEnums.filterEnumOption('不存在的行业', veterinary), false)
  for (const name of ['ali_conf_list', 'wx_conf_list']) {
    const field = huifupayStructured.structuredDefinition(name, false, publishedForm).fields.find(field => field.name === 'mcc')
    const selectable = huifupayEnums.getFieldEnumOptions(field, 'LEGACY-CODE')
    assert.equal(selectable.length, 366)
    assert.equal(selectable.find(option => option.value === '0742').label, veterinary.label)
    assert.deepEqual(selectable.at(-1), { value: 'LEGACY-CODE', label: '原编码（LEGACY-CODE）' })
    assert.equal(huifupayEnums.getFieldEnumOptions(field).length, 365)
  }
  assert.equal(huifupayOptions.huifupayMccOptions.length, 444)
  assert.equal(huifupayStructured.structuredDefinition('card_info', false, publishedForm).fields.some(field => field.options === options), false)
})

test('进件行业和经营类型下拉正确回显及提交字符串编码，搜索与清空不修改其他字段', async () => {
  const { descriptor } = parse(fs.readFileSync(path.join(__dirname, '../components/applyment/ApplymentFields.vue'), 'utf8'))
  const component = evaluate(compileScript(descriptor, { id: 'applyment-industry-test', inlineTemplate: true }).content, {
    vue: Vue, '../../utils/huifupayMaterials': huifupayMaterials, '../../utils/huifupayEnums': huifupayEnums, './SettlementCard.vue': { render: () => null }, './StructuredField.vue': { render: () => null }, './FlatBusinessField.vue': { render: () => null }, './BranchSelect.vue': { render: () => null }, '../../utils/huifupayBranches': huifupayBranches, '../../utils/huifupayStructured': huifupayStructured, './MaterialImage.vue': { render: () => null }, '../../utils/huifupayOptions': huifupayOptions, './AreaSelect.vue': { render: () => null }, '../../utils/huifupayAreas': huifupayAreas,
  }).default
  const node = type => ({ type, children: [], parent: null })
  const renderer = Vue.createRenderer({ createElement: node, createText: node, createComment: node, setText() {}, setElementText() {}, patchProp() {}, insert(n, p) { p.children.push(n); n.parent = p }, remove() {}, parentNode: n => n.parent, nextSibling: () => null })
  const Wrapper = Vue.defineComponent({ setup(_, { slots }) { return () => Vue.h('wrapper', null, slots.default?.()) } })
  const selects = []
  const Select = Vue.defineComponent({ props: { value: String, options: Array, showSearch: Boolean, filterOption: Function }, emits: ['update:value'], setup(props, { emit }) { selects.push({ props, emit }); return () => Vue.h('select') } })
  const original = Object.freeze({ mcc: '0742', busi_type: '2' }), model = Vue.ref(original)
  const app = renderer.createApp({ render: () => Vue.h(component, {
    fields: [{ name: 'mcc', label: '所属行业', kind: 'text' }, { name: 'busi_type', label: '经营类型', kind: 'text' }],
    modelValue: model.value, uploadMaterial() {}, 'onUpdate:modelValue': value => { model.value = value },
  }) })
  for (const name of ['AInputPassword', 'ARow', 'ACol', 'AFormItem', 'ASpace', 'AInput', 'AButton', 'AUpload', 'ATypographyText', 'ATypographyParagraph', 'ATextarea', 'ADatePicker']) app.component(name, Wrapper)
  app.component('AFormItemRest', appRequire('ant-design-vue/lib/form/FormItemContext').default)
  app.component('ASelect', Select)
  app.mount(node('root'))
  try {
    assert.equal(selects.length, 2); assert.equal(selects[0].props.value, '0742'); assert.equal(selects[1].props.value, '2')
    assert.equal(selects[0].props.showSearch, true)
    assert(selects[0].props.filterOption('兽医', selects[0].props.options.find(option => option.value === '0742')))
    assert.deepEqual(selects[1].props.options, [{ value: '1', label: '实体' }, { value: '2', label: '虚拟' }])
    selects[0].emit('update:value', '5411'); await Vue.nextTick(); assert.deepEqual({ ...model.value }, { mcc: '5411', busi_type: '2' })
    selects[1].emit('update:value', '1'); await Vue.nextTick(); assert.deepEqual({ ...model.value }, { mcc: '5411', busi_type: '1' })
    selects[0].emit('update:value', undefined); await Vue.nextTick(); assert.equal(model.value.mcc, undefined); assert.equal(model.value.busi_type, '1')
    assert.deepEqual(original, { mcc: '0742', busi_type: '2' })
  } finally { app.unmount() }
})

test('私有材料预览隔离旧请求，支持重试并释放临时图片 URL', async () => {
  const { descriptor } = parse(fs.readFileSync(path.join(__dirname, '../components/applyment/MaterialImage.vue'), 'utf8'))
  const component = evaluate(compileScript(descriptor, { id: 'material-image-test' }).content, { vue: Vue }).default
  component.render = () => null
  const node = type => ({ type, children: [] })
  const renderer = Vue.createRenderer({ createElement: node, createText: node, createComment: node, setText() {}, setElementText() {}, patchProp() {}, insert(n, p) { p.children.push(n) }, remove() {}, parentNode: () => null, nextSibling: () => null })
  const created = [], revoked = [], requests = []
  const createUrl = URL.createObjectURL, revokeUrl = URL.revokeObjectURL
  URL.createObjectURL = blob => { created.push(blob); return `blob:private-${created.length}` }
  URL.revokeObjectURL = url => revoked.push(url)
  const props = Vue.reactive({ applicationId: 7, reference: 'material:9', label: '证照图片', loadMaterial: (id, material) => new Promise((resolve, reject) => requests.push({ id, material, resolve, reject })) })
  const app = renderer.createApp({ render: () => Vue.h(component, props) })
  const flush = async () => { await new Promise(resolve => setImmediate(resolve)); await Vue.nextTick() }
  let unmounted = false
  try {
    app.mount(node('root'))
    const state = app._instance.subTree.component.setupState
    assert.equal(state.loading, true); assert.equal(requests[0].id, 7); assert.equal(requests[0].material, 9)
    props.applicationId = 8; props.reference = 'material:10'; await Vue.nextTick()
    requests[0].resolve(new Blob(['old'], { type: 'image/png' })); await flush()
    assert.equal(created.length, 0)
    requests[1].resolve(new Blob(['current'], { type: 'image/png' })); await flush()
    assert.equal(state.url, 'blob:private-1'); assert.equal(state.loading, false)
    props.reference = 'material:11'; await Vue.nextTick()
    assert.deepEqual(revoked, ['blob:private-1']); assert.equal(state.url, '')
    requests[2].reject(new Error('forbidden')); await flush()
    assert.match(state.error, /预览失败/)
    const retry = state.load()
    requests[3].resolve(new Blob(['error'], { type: 'application/json' })); await retry
    assert.equal(created.length, 1); assert.match(state.error, /预览失败/)
    const success = state.load()
    requests[4].resolve(new Blob(['image'], { type: 'image/jpeg' })); await success
    assert.equal(state.url, 'blob:private-2'); assert.equal(state.error, '')
    props.reference = 'https://untrusted.example/image.png'; await Vue.nextTick()
    assert.equal(requests.length, 5); assert.equal(state.url, ''); assert.deepEqual(revoked, ['blob:private-1', 'blob:private-2'])
    props.reference = 'material:12'; await Vue.nextTick()
    app.unmount(); unmounted = true
    requests[5].resolve(new Blob(['late'], { type: 'image/png' })); await flush()
    assert.equal(created.length, 2)
  } finally { if (!unmounted) app.unmount(); URL.createObjectURL = createUrl; URL.revokeObjectURL = revokeUrl }
})

test('新建进件直接选图：自动创建草稿、并发复用同一申请、创建失败可重试且保留资料', async () => {
  const { descriptor } = parse(fs.readFileSync(path.join(__dirname, '../components/applyment/ApplymentPage.vue'), 'utf8'))
  const component = evaluate(compileScript(descriptor, { id: 'auto-draft-test' }).content, {
    vue: Vue, '../IdentitySelect/IdentitySelect.vue': { render: () => null }, './ApplymentChannelCard.vue': { render: () => null }, './GroupedApplymentForm.vue': { render: () => null }, './RealNamePanel.vue': { render: () => null }, './ApplymentChannelStatus.vue': { render: () => null }, '../../utils/huifupayRealName': huifupayRealName, './ApplymentFields.vue': { render: () => null }, './ApplymentReadOnlyForm.vue': { render: () => null }, './BusinessApplymentForm.vue': { render: () => null }, '../../utils/huifupayBusiness': huifupayBusiness, '../../utils/huifupayRequiredFields': huifupayRequiredFields, '../JeepayTable/JeepayTable.vue': { render: () => null }, '../JeepayTable/JeepayTableColumns.vue': { render: () => null },
  }).default
  component.render = () => null
  const node = type => ({ type, children: [] })
  const renderer = Vue.createRenderer({ createElement: node, createText: node, createComment: node, setText() {}, setElementText() {}, patchProp() {}, insert(n, p) { p.children.push(n) }, remove() {}, parentNode: () => null, nextSibling: () => null })
  const oldWindow = global.window
  global.window = { addEventListener() {}, removeEventListener() {}, confirm: () => true }
  try {
    const calls = []; let resolve, reject
    const api = { schema: async () => ({ version: 'v1' }), apps: async () => [], create: data => { calls.push(data); return new Promise((ok, fail) => { resolve = ok; reject = fail }) } }
    const app = renderer.createApp(component, { api, canAccess: () => true })
    app.mount(node('root'))
    try {
      await new Promise(resolve => setImmediate(resolve))
      const state = app._instance.setupState
      await state.create()
      await assert.rejects(() => state.ensureApplication(), /先选择/)
      assert.equal(calls.length, 0)
      state.form.appId = 'APP1'; state.form.basic = { reg_name: '已填写的商户名称' }
      const first = state.ensureApplication(), second = state.ensureApplication()
      assert.equal(calls.length, 1); assert.equal(calls[0].basic.reg_name, '已填写的商户名称')
      state.close(); assert.equal(state.visible, true)
      reject(new Error('网络异常'))
      await assert.rejects(() => first, /网络异常/); await assert.rejects(() => second, /网络异常/)
      assert.equal(state.busy, false); assert.equal(state.form.basic.reg_name, '已填写的商户名称'); assert.equal(state.detail.id, undefined)
      const retry = state.ensureApplication(); resolve({ id: 7, appId: 'APP1', version: 1 })
      assert.equal(await retry, 7); assert.equal(await state.ensureApplication(), 7); assert.equal(calls.length, 2)
      assert.equal(state.form.basic.reg_name, '已填写的商户名称')
    } finally { app.unmount() }
  } finally { global.window = oldWindow }
})

test('无申请 ID 的图片选择在取得自动草稿后继续上传，成功绑定材料并保留其他字段', async () => {
  const { descriptor } = parse(fs.readFileSync(path.join(__dirname, '../components/applyment/ApplymentFields.vue'), 'utf8'))
  const component = evaluate(compileScript(descriptor, { id: 'auto-upload-test' }).content, {
    vue: Vue, '../../utils/huifupayMaterials': huifupayMaterials, '../../utils/huifupayEnums': huifupayEnums, './SettlementCard.vue': { render: () => null }, './StructuredField.vue': { render: () => null }, './FlatBusinessField.vue': { render: () => null }, './BranchSelect.vue': { render: () => null }, '../../utils/huifupayBranches': huifupayBranches, '../../utils/huifupayStructured': huifupayStructured, './MaterialImage.vue': { render: () => null }, '../../utils/huifupayOptions': huifupayOptions, './AreaSelect.vue': { render: () => null }, '../../utils/huifupayAreas': huifupayAreas,
  }).default
  component.render = () => null
  const node = type => ({ type, children: [] })
  const renderer = Vue.createRenderer({ createElement: node, createText: node, createComment: node, setText() {}, setElementText() {}, patchProp() {}, insert(n, p) { p.children.push(n) }, remove() {}, parentNode: () => null, nextSibling: () => null })
  const data = Vue.reactive({ id: undefined, model: { reg_name: '商户', license_pic: '' } })
  const events = [], errors = []
  const app = renderer.createApp({ render: () => Vue.h(component, {
    fields: [], modelValue: data.model, applicationId: data.id,
    ensureApplication: async () => { events.push('draft'); data.id = 7; await Vue.nextTick(); return 7 },
    uploadMaterial: async (id, type) => { events.push([id, type]); return { value: 'material:9' } },
    'onUpdate:modelValue': value => { data.model = value }, onError: value => errors.push(value),
  }) })
  app.mount(node('root'))
  try {
    const state = app._instance.subTree.component.setupState
    await state.upload({ name: 'license_pic', description: '文件类型：F07' }, { name: 'license.png', size: 128 })
    assert.deepEqual(events, ['draft', [7, 'F07']]); assert.equal(data.model.license_pic, 'material:9'); assert.equal(data.model.reg_name, '商户'); assert.deepEqual(errors, [])
  } finally { app.unmount() }
  const readonly = renderer.createApp(component, { fields: [], modelValue: { license_pic: 'material:9' }, applicationId: 7, uploadMaterial: async () => { throw new Error('只读不得上传') } })
  readonly.provide('jeepayApplymentReadOnly', true); readonly.mount(node('root'))
  try { assert.equal(await readonly._instance.setupState.upload({ name: 'license_pic' }, { name: 'new.png', size: 128 }), false) }
  finally { readonly.unmount() }
})

test('地区字典可按全路径及编码搜索，省市区联动保留无关字段并清理旧子级', () => {
  const { areaOptions, filterArea, selectArea } = huifupayAreas
  assert.equal(areaOptions.province.length, 31); assert.equal(areaOptions.city.length, 369); assert.equal(areaOptions.district.length, 3058)
  const district = areaOptions.district.find(item => item.value === '110105')
  assert(filterArea('北京', district)); assert(filterArea('朝阳', district)); assert(filterArea(' 110105 ', district))
  assert(areaOptions.district.some(item => item.value === '620200' && item.city === '620200'))
  const original = Object.freeze({ prov_id: '310000', area_id: '310100', district_id: '310101', reg_prov_id: '310000', reg_area_id: '310100', reg_district_id: '310101', detail_addr: '详细地址' })
  const selected = selectArea(original, 'district_id', '110105')
  assert.equal(selected.prov_id, '110000'); assert.equal(selected.area_id, '110100'); assert.equal(selected.detail_addr, '详细地址')
  assert.equal(original.prov_id, '310000')
  const province = selectArea(selected, 'prov_id', '320000')
  assert.equal(province.area_id, undefined); assert.equal(province.district_id, undefined); assert.equal(province.reg_area_id, '310100')
  const registration = selectArea(original, 'reg_area_id', '110100')
  assert.equal(registration.reg_prov_id, '110000'); assert.equal(registration.reg_district_id, undefined); assert.equal(registration.prov_id, '310000')
  const bank = selectArea({ prov_id: '110000', area_id: '110100', card_no: '原账号' }, 'prov_id', undefined)
  assert.equal(bank.area_id, undefined); assert.equal(bank.card_no, '原账号'); assert.equal('district_id' in bank, false)
})

test('支行 Excel 字典保留字符串编码，合并重复联行号，限制搜索结果并拒绝歧义总行自动填入', () => {
  const rows = JSON.parse(fs.readFileSync(path.join(__dirname, '../data/huifupay-bank-branches.json'), 'utf8'))
  assert.equal(rows.length, 154513)
  const { createBranchIndex, searchBranches, selectBranch } = huifupayBranches
  const index = createBranchIndex(rows)
  assert.equal(index.size, 154484)
  const first = index.get('001100001509')
  assert.equal(first.bankCode, '00010000'); assert.match(first.label, /中国人民银行营业管理部营业室/)
  assert.equal(searchBranches(index, '001100001509')[0].value, '001100001509')
  assert(searchBranches(index, '中国人民银行 营业管理部').some(item => item.value === first.value))
  assert.equal(searchBranches(index, '').length, 100)
  assert.deepEqual(searchBranches(index, '不存在的支行名称'), [])
  assert.equal(searchBranches(index, '不存在的支行名称', first.value)[0].value, first.value)
  assert.equal(searchBranches(index, 'NO_MATCH_987654321', 'old-code')[0].value, 'old-code')
  assert.equal(index.has('aaaaaa005001'), false)
  const ambiguous = index.get('314823000019')
  assert.equal(ambiguous.bankCode, undefined)
  const original = Object.freeze({ card_no: '原账号', bank_code: '旧总行', prov_id: '110000', custom: '保留' })
  const selected = selectBranch(original, first.value, first)
  assert.equal(selected.branch_code, '001100001509'); assert.equal(selected.bank_code, '00010000'); assert.equal(selected.custom, '保留'); assert.equal(original.bank_code, '旧总行')
  assert.equal(selectBranch(original, ambiguous.value, ambiguous).bank_code, undefined)
  const cleared = selectBranch(selected, undefined)
  assert.equal(cleared.branch_code, undefined); assert.equal(cleared.branch_name, undefined); assert.equal(cleared.bank_code, '00010000')
})

test('支行字典从本站按需加载，共用请求和索引，失败后允许重试', async () => {
  const { loadBranches } = evaluate(fs.readFileSync(path.join(__dirname, '../utils/huifupayBranches.ts'), 'utf8'), { '../data/huifupay-bank-branches.json?url': '/local-dictionary.json' })
  const oldFetch = global.fetch; let count = 0, finish
  global.fetch = url => { assert.equal(url, '/local-dictionary.json'); count++; return new Promise(resolve => { finish = resolve }) }
  try {
    const first = loadBranches(), second = loadBranches()
    assert.equal(first, second); assert.equal(count, 1)
    finish({ ok: false }); await assert.rejects(() => first, /加载失败/)
    const retry = loadBranches(); assert.equal(count, 2)
    finish({ ok: true, json: async () => [['001100001509', '中国人民银行营业管理部营业室', '00010000', '中国人民银行']] })
    const result = await retry; assert.equal(result.size, 1); assert.equal(await loadBranches(), result); assert.equal(count, 2)
  } finally { global.fetch = oldFetch }
})

test('结算账户表单通过地区与支行下拉提交编码，保留高级资料并正确清空旧市编码', async () => {
  const { descriptor } = parse(fs.readFileSync(path.join(__dirname, '../components/applyment/SettlementCard.vue'), 'utf8'))
  const areas = [], branches = [], labels = []
  const Area = Vue.defineComponent({ props: ['value', 'kind', 'province'], emits: ['update:value'], setup(props, { emit }) { areas.push({ props, emit }); return () => Vue.h('select') } })
  const Branch = Vue.defineComponent({ props: ['value'], emits: ['select'], setup(props, { emit }) { branches.push({ props, emit }); return () => Vue.h('select') } })
  const component = evaluate(compileScript(descriptor, { id: 'settlement-dictionary-test', inlineTemplate: true }).content, {
    vue: Vue, '../../utils/huifupayRequiredFields': huifupayRequiredFields, './AreaSelect.vue': Area, './BranchSelect.vue': Branch, './StructuredField.vue': { render: () => null }, './FlatBusinessField.vue': { render: () => null }, '../../utils/huifupayStructured': huifupayStructured, '../../utils/huifupayAreas': huifupayAreas, '../../utils/huifupayBranches': huifupayBranches,
  }).default
  const node = type => ({ type, children: [], parent: null })
  const renderer = Vue.createRenderer({ createElement: node, createText: node, createComment: node, setText() {}, setElementText() {}, patchProp() {}, insert(n, p, anchor) { if (n.parent) n.parent.children.splice(n.parent.children.indexOf(n), 1); const i = anchor ? p.children.indexOf(anchor) : -1; if (i < 0) p.children.push(n); else p.children.splice(i, 0, n); n.parent = p }, remove(n) { if (n.parent) { n.parent.children.splice(n.parent.children.indexOf(n), 1); n.parent = null } }, parentNode: n => n.parent, nextSibling: n => n?.parent?.children[n.parent.children.indexOf(n) + 1] || null })
  const Wrapper = Vue.defineComponent({ setup(_, { slots }) { return () => Vue.h('wrapper', null, slots.default?.()) } })
  const original = JSON.stringify({ card_type: '0', card_no: '原卡号', prov_id: '110000', area_id: '110100', cert_no: '高级资料保留' })
  const model = Vue.ref(original)
  const app = renderer.createApp({ render: () => Vue.h(component, { definition: huifupayStructured.structuredDefinition('card_info', false, publishedForm), modelValue: model.value, 'onUpdate:modelValue': value => model.value = value }) })
  for (const name of ['ARow', 'ACol', 'ASelect', 'AInput', 'AAlert', 'ACollapse', 'ACollapsePanel', 'ATextarea', 'ADatePicker']) app.component(name, Wrapper)
  app.component('AFormItemRest', appRequire('ant-design-vue/lib/form/FormItemContext').default)
  app.component('AFormItem', Vue.defineComponent({ props: ['label'], setup(props, { slots }) { labels.push(props.label); return () => Vue.h('item', null, slots.default?.()) } }))
  app.mount(node('root'))
  try {
    assert(!labels.includes('总行银行编码')); assert(labels.includes('支行联行号'))
    assert.equal(areas[0].props.value, '110000'); assert.equal(areas[1].props.value, '110100')
    areas[0].emit('update:value', '310000'); await Vue.nextTick()
    assert.equal(JSON.parse(model.value).area_id, undefined); assert.equal(JSON.parse(model.value).cert_no, '高级资料保留')
    areas[1].emit('update:value', '310100'); await Vue.nextTick()
    assert.equal(JSON.parse(model.value).area_id, '310100')
    const item = huifupayBranches.createBranchIndex([['001100001509', '中国人民银行营业管理部营业室', '00010000', '中国人民银行']]).get('001100001509')
    branches[0].emit('select', item.value, item); await Vue.nextTick()
    const card = JSON.parse(model.value)
    assert.equal(card.branch_code, '001100001509'); assert.equal(card.bank_code, '00010000'); assert.equal(card.card_no, '原卡号'); assert.equal(card.prov_id, '310000')
    branches[0].emit('select', undefined); await Vue.nextTick()
    assert.equal(JSON.parse(model.value).branch_code, undefined); assert.equal(JSON.parse(model.value).bank_code, '00010000')
    assert.equal(JSON.parse(original).area_id, '110100')
  } finally { app.unmount() }
})

test('进件日期控件回显原日期，选择和清空保持 yyyyMMdd 字符串且不改变其他资料', async () => {
  const { descriptor } = parse(fs.readFileSync(path.join(__dirname, '../components/applyment/ApplymentFields.vue'), 'utf8'))
  const component = evaluate(compileScript(descriptor, { id: 'applyment-dates-test', inlineTemplate: true }).content, {
    vue: Vue, '../../utils/huifupayMaterials': huifupayMaterials, '../../utils/huifupayEnums': huifupayEnums, './SettlementCard.vue': { render: () => null }, './StructuredField.vue': { render: () => null }, './FlatBusinessField.vue': { render: () => null }, './BranchSelect.vue': { render: () => null }, '../../utils/huifupayBranches': huifupayBranches, '../../utils/huifupayStructured': huifupayStructured, './MaterialImage.vue': { render: () => null }, './AreaSelect.vue': { render: () => null }, '../../utils/huifupayOptions': huifupayOptions, '../../utils/huifupayAreas': huifupayAreas,
  }).default
  const node = type => ({ type, children: [], parent: null })
  const renderer = Vue.createRenderer({ createElement: node, createText: node, createComment: node, setText() {}, setElementText() {}, patchProp() {}, insert(n, p) { p.children.push(n); n.parent = p }, remove() {}, parentNode: n => n.parent, nextSibling: () => null })
  const Wrapper = Vue.defineComponent({ setup(_, { slots }) { return () => Vue.h('wrapper', null, slots.default?.()) } })
  const pickers = []
  const Picker = Vue.defineComponent({ props: ['value', 'format', 'valueFormat'], emits: ['update:value'], setup(props, { emit }) { pickers.push({ props, emit }); return () => Vue.h('input') } })
  const names = ['license_begin_date', 'license_end_date', 'found_date', 'legal_cert_begin_date', 'legal_cert_end_date']
  const original = Object.freeze({ license_begin_date: '20261208', reg_name: '原商户名称' })
  const model = Vue.ref(original)
  const app = renderer.createApp({ render: () => Vue.h(component, { fields: names.map(name => ({ name, label: name, kind: 'text' })), modelValue: model.value, uploadMaterial() {}, 'onUpdate:modelValue': value => { model.value = value } }) })
  for (const name of ['AInputPassword', 'ARow', 'ACol', 'AFormItem', 'ASpace', 'AInput', 'AButton', 'AUpload', 'ATypographyText', 'ATypographyParagraph', 'ASelect', 'ATextarea']) app.component(name, Wrapper)
  app.component('AFormItemRest', appRequire('ant-design-vue/lib/form/FormItemContext').default)
  app.component('ADatePicker', Picker)
  app.mount(node('root'))
  try {
    assert.equal(pickers.length, 5)
    assert.equal(pickers[0].props.value, '20261208'); assert.equal(pickers[1].props.value, undefined)
    assert(pickers.every(item => item.props.format === 'YYYY-MM-DD' && item.props.valueFormat === 'YYYYMMDD'))
    pickers[2].emit('update:value', '20200229'); await Vue.nextTick()
    assert.equal(model.value.found_date, '20200229'); assert.equal(model.value.reg_name, '原商户名称')
    pickers[0].emit('update:value', null); await Vue.nextTick()
    assert.equal(model.value.license_begin_date, undefined); assert.equal(original.license_begin_date, '20261208')
    assert.equal(JSON.parse(JSON.stringify(model.value)).license_begin_date, undefined)
  } finally { app.unmount() }
})

test('汇付嵌套字段契约覆盖对象和数组，日期/材料有控件定义，空分组不提交且未知字段保留', () => {
  const { parseStructured: parseValue, serializeStructured: serialize } = huifupayStructured
  const definition = (name, individual = false) => huifupayStructured.structuredDefinition(name, individual, publishedForm)
  for (const name of ['beneficiary_info', 'card_info', 'settle_config', 'cash_config', 'elec_acct_config', 'share_holder_info_list', 'extended_material_list', 'material_card_info']) assert(definition(name)?.fields.length)
  assert.equal(definition('cash_config', true).type, 'array')
  assert.equal(definition('elec_acct_config').fields.find(f => f.name === 'elec_card_list').definition.type, 'array')
  assert.equal(definition('beneficiary_info').fields.find(f => f.name === 'bo_dead_line').kind, 'date')
  assert.equal(definition('extended_material_list').fields.find(f => f.name === 'file_id').kind, 'material')
  assert(definition('sign_user_info', true).fields.some(f => f.name === 'email'))
  for (const name of ['ali_conf_list', 'wx_conf_list', 'agreement_info']) assert(definition(name)?.fields.length)
  assert(!definition('card_info').fields.some(f => f.name === 'bank_code'))
  for (const [value, type] of [['null', 'object'], ['[]', 'object'], ['{}', 'array'], ['[null]', 'array'], ['broken', 'object']]) assert.throws(() => parseValue(value, type))
  assert.equal(serialize({}), undefined); assert.equal(serialize([]), undefined)
  assert.equal(serialize({ min_amt: '0.00', custom: '保留', empty: undefined }), '{"min_amt":"0.00","custom":"保留"}')
  assert.equal(serialize({ nested: '[{"card_no":"00123"}]' }), '{"nested":"[{\\"card_no\\":\\"00123\\"}]"}')
})

test('折叠列表支持增删和回显，异步图片回填按稳定行标识隔离，异常历史资料不覆盖', async () => {
  const { descriptor } = parse(fs.readFileSync(path.join(__dirname, '../components/applyment/StructuredField.vue'), 'utf8'))
  const component = evaluate(compileScript(descriptor, { id: 'structured-array-test' }).content, { vue: Vue, '../IdentitySelect/IdentitySelect.vue': { render: () => null }, './ApplymentChannelCard.vue': { render: () => null }, './GroupedApplymentForm.vue': { render: () => null }, './RealNamePanel.vue': { render: () => null }, './ApplymentChannelStatus.vue': { render: () => null }, '../../utils/huifupayRealName': huifupayRealName, './ApplymentFields.vue': { render: () => null }, './ApplymentReadOnlyForm.vue': { render: () => null }, './BusinessApplymentForm.vue': { render: () => null }, '../../utils/huifupayBusiness': huifupayBusiness, '../../utils/huifupayRequiredFields': huifupayRequiredFields, '../../utils/huifupayStructured': huifupayStructured }).default
  component.render = () => null
  const node = type => ({ type, children: [] })
  const renderer = Vue.createRenderer({ createElement: node, createText: node, createComment: node, setText() {}, setElementText() {}, patchProp() {}, insert(n, p) { p.children.push(n) }, remove() {}, parentNode: () => null, nextSibling: () => null })
  const model = Vue.ref('[{"bo_name":"第一位","future":"保留"},{"bo_name":"第二位"}]')
  const app = renderer.createApp({ render: () => Vue.h(component, { definition: huifupayStructured.structuredDefinition('beneficiary_info', false, publishedForm), modelValue: model.value, uploadMaterial() {}, 'onUpdate:modelValue': value => model.value = value }) })
  app.mount(node('root'))
  try {
    const state = app._instance.subTree.component.setupState
    const firstKey = state.entryKeys[0], secondKey = state.entryKeys[1]
    state.changeEntry(firstKey, { ...state.entries[0], bo_name: '修改姓名' }); await Vue.nextTick()
    assert.equal(JSON.parse(model.value)[0].future, '保留'); assert.equal(state.entryKeys[0], firstKey)
    state.remove(0); await Vue.nextTick()
    state.changeEntry(firstKey, { bo_name: '旧上传回调' }); assert.equal(JSON.parse(model.value)[0].bo_name, '第二位')
    state.changeEntry(secondKey, { bo_name: '正确行' }); await Vue.nextTick()
    assert.equal(JSON.parse(model.value)[0].bo_name, '正确行')
    state.changeEntry(secondKey, { bo_name: '刚修改的姓名' }); state.add(); await Vue.nextTick(); assert.equal(JSON.parse(model.value).length, 2); assert.equal(JSON.parse(model.value)[0].bo_name, '刚修改的姓名')
    state.remove(1); await Vue.nextTick(); state.remove(0); await Vue.nextTick(); assert.equal(model.value, undefined)
    model.value = 'broken'; await Vue.nextTick(); assert.equal(state.invalid, true)
    state.update([]); assert.equal(model.value, 'broken')
  } finally { app.unmount() }
})

test('精简开户只显示必填/场景必填，长期、线上和不同结算主体隐藏不适用资料，原值不丢失', () => {
  const { requiredApplymentFields: visible } = huifupayRequiredFields
  const fields = [
    { name: 'reg_name', required: true }, { name: 'remarks' }, { name: 'beneficiary_info' }, { name: 'settle_config' },
    { name: 'legal_cert_validity_type' }, { name: 'legal_cert_end_date', required: true },
    ...['license_end_date', 'reg_capital', 'detail_addr', 'store_header_pic', 'reg_acct_pic', 'settle_card_front_pic', 'auth_entrust_pic', 'material_card_info', 'mer_icp'].map(name => ({ name, condition: true })),
  ]
  const original = Object.freeze({ reg_name: '商户', remarks: '原备注', settle_config: '{"custom":"保持"}', ent_type: '5', scene_type: 'ONLINE', legal_cert_validity_type: '1', license_validity_type: '1', card_info: '{"card_type":"0"}' })
  const names = visible(fields, original).map(f => f.name)
  assert.deepEqual(names, ['reg_name', 'legal_cert_validity_type', 'reg_acct_pic'])
  assert.equal(original.remarks, '原备注'); assert.equal(original.settle_config, '{"custom":"保持"}')
  const privateNames = visible(fields, { ...original, card_info: '{"card_type":"2"}', ent_type: '3', scene_type: 'OFFLINE', legal_cert_validity_type: '0' }).map(f => f.name)
  for (const name of ['settle_card_front_pic', 'auth_entrust_pic', 'material_card_info', 'store_header_pic', 'reg_capital', 'legal_cert_end_date']) assert(privateNames.includes(name))
  assert(!privateNames.includes('reg_acct_pic')); assert(!privateNames.includes('remarks'))
})

test('精简结算字段保留有效期控制及条件必填，不显示纯可选项，并按对公对私切换', () => {
  const { requiredStructuredFields: visible } = huifupayRequiredFields
  const definitions = huifupayStructured.structuredDefinition('card_info', false, publishedForm).fields
  const publicNames = visible(definitions, { card_type: '0' }).map(f => f.name)
  assert(publicNames.includes('branch_code')); assert(!publicNames.includes('cert_type')); assert(!publicNames.includes('is_settle_default')); assert(!publicNames.includes('branch_name'))
  const privateNames = visible(definitions, { card_type: '1', cert_validity_type: '1' }).map(f => f.name)
  assert(privateNames.includes('cert_type')); assert(privateNames.includes('cert_no')); assert(privateNames.includes('cert_validity_type'))
  assert(!privateNames.includes('branch_code')); assert(!privateNames.includes('cert_end_date'))
  const personal = visible(huifupayStructured.structuredDefinition('card_info', true, publishedForm).fields, { card_type: '1', cert_validity_type: '0' }, true).map(f => f.name)
  for (const name of ['cert_type', 'cert_no', 'cert_validity_type', 'cert_begin_date', 'cert_end_date', 'mp']) assert(personal.includes(name))
  assert(!personal.includes('is_settle_default'))
})

test('公共编码与字段专属枚举隔离，自然人证件保留前导零，股东及微信证件按接口限制', () => {
  const { getFieldEnumOptions: options, filterEnumOption: filter } = huifupayEnums
  const natural = options({ name: 'legal_cert_type' })
  assert.equal(natural.length, 15); assert(natural.some(o => o.value === '00' && o.label === '身份证'))
  assert(natural.some(o => o.value === '13' && o.label === '外国人居留证'))
  assert(!natural.some(o => o.value === '12'))
  assert(filter('00', natural[0])); assert(filter('身份证', natural[0])); assert(!filter('营业执照', natural[0]))
  assert.equal(options({ name: 'reg_name' }), undefined)
  const saved = options({ name: 'legal_cert_type' }, 'UNKNOWN_CODE')
  assert.equal(saved.at(-1).value, 'UNKNOWN_CODE'); assert.equal(natural.length, 15)
  const shareholder = huifupayStructured.structuredDefinition('share_holder_info_list', false, publishedForm).fields.find(f => f.name === 'cert_type')
  assert(options(shareholder).some(o => o.value === '12' && o.label === '营业执照'))
  assert(!options(shareholder).some(o => o.value === '13'))
  const ali = huifupayStructured.structuredDefinition('ali_conf_list', false, publishedForm).fields
  const wx = huifupayStructured.structuredDefinition('wx_conf_list', false, publishedForm).fields
  assert.equal(options(ali.find(f => f.name === 'pay_scene')).find(o => o.value === '1').label, '线下扫码')
  assert.equal(options(wx.find(f => f.name === 'pay_scene')).find(o => o.value === '2').label, '线下公众号')
  const real = wx.find(f => f.name === 'wx_real_name_info').definition.fields
  const aliReal = ali.find(f => f.name === 'al_real_name_info').definition.fields
  assert.equal(options(real.find(f => f.name === 'cert_type')).length, 10)
  assert.equal(options(aliReal.find(f => f.name === 'cert_type')).length, 8)
  assert.deepEqual(options(real.find(f => f.name === 'finance_institution_flag')).map(o => o.value), ['true', 'false'])
  const certificates = options(real.find(f => f.name === 'contact_id_doc_type'))
  assert.deepEqual(certificates.map(o => o.value), ['00', '01', '11', '13', '14', '15'])
  assert.equal(options({ name: 'cert_type', options: [{ value: 'INSTITUTION', label: '机构' }] })[0].value, 'INSTITUTION')
})

test('证件类型真实模板使用可搜索下拉，选择提交编码字符串且清空不修改其他资料', async () => {
  const { descriptor } = parse(fs.readFileSync(path.join(__dirname, '../components/applyment/ApplymentFields.vue'), 'utf8'))
  const component = evaluate(compileScript(descriptor, { id: 'certificate-select-test', inlineTemplate: true }).content, {
    vue: Vue, '../../utils/huifupayMaterials': huifupayMaterials, '../../utils/huifupayEnums': huifupayEnums, './SettlementCard.vue': { render: () => null }, './StructuredField.vue': { render: () => null }, './FlatBusinessField.vue': { render: () => null }, './BranchSelect.vue': { render: () => null }, '../../utils/huifupayBranches': huifupayBranches, '../../utils/huifupayStructured': huifupayStructured, './MaterialImage.vue': { render: () => null }, './AreaSelect.vue': { render: () => null }, '../../utils/huifupayOptions': huifupayOptions, '../../utils/huifupayAreas': huifupayAreas,
  }).default
  const node = type => ({ type, children: [], parent: null })
  const renderer = Vue.createRenderer({ createElement: node, createText: node, createComment: node, setText() {}, setElementText() {}, patchProp() {}, insert(n, p) { p.children.push(n); n.parent = p }, remove() {}, parentNode: n => n.parent, nextSibling: () => null })
  const Wrapper = Vue.defineComponent({ setup(_, { slots }) { return () => Vue.h('wrapper', null, slots.default?.()) } })
  let picker
  const Select = Vue.defineComponent({ props: { value: String, options: Array, showSearch: Boolean, filterOption: Function }, emits: ['update:value'], setup(props, { emit }) { picker = { props, emit }; return () => Vue.h('select') } })
  const original = Object.freeze({ legal_cert_type: '01', reg_name: '原名称' }), model = Vue.ref(original)
  const app = renderer.createApp({ render: () => Vue.h(component, { fields: [{ name: 'legal_cert_type', label: '法人证件类型', kind: 'text' }], modelValue: model.value, uploadMaterial() {}, 'onUpdate:modelValue': value => model.value = value }) })
  for (const name of ['AInputPassword', 'ARow', 'ACol', 'AFormItem', 'ASpace', 'AInput', 'AButton', 'AUpload', 'ATypographyText', 'ATypographyParagraph', 'ATextarea', 'ADatePicker']) app.component(name, Wrapper)
  app.component('AFormItemRest', appRequire('ant-design-vue/lib/form/FormItemContext').default); app.component('ASelect', Select)
  app.mount(node('root'))
  try {
    assert.equal(picker.props.value, '01'); assert.equal(picker.props.showSearch, true)
    assert(picker.props.filterOption('护照', picker.props.options.find(o => o.value === '01')))
    picker.emit('update:value', '00'); await Vue.nextTick()
    assert.equal(model.value.legal_cert_type, '00'); assert.equal(model.value.reg_name, '原名称'); assert.equal(original.legal_cert_type, '01')
    picker.emit('update:value', undefined); await Vue.nextTick(); assert.equal(model.value.legal_cert_type, undefined)
  } finally { app.unmount() }
})

test('隐藏材料类型控件后仍按字段及场景自动传入 file_type，缺少类型不猜选', () => {
  const resolve = huifupayMaterials.resolveMaterialFileType
  for (const [name, type] of [['settle_card_front_pic', 'F13'], ['store_header_pic', 'F22'], ['store_indoor_pic', 'F24'], ['store_cashier_desk_pic', 'F105']]) {
    assert.equal(resolve({ name, description: `通过图片上传接口，文件类型：${type}` }, {}), type)
  }
  assert.equal(resolve({ name: 'legal_cert_front_pic', description: '文件类型F40' }, {}), 'F40')
  const authorization = { name: 'auth_entrust_pic', description: '文件类型：F15；开通银行电子账户需提供F520' }
  assert.equal(resolve(authorization, {}), 'F15')
  assert.equal(resolve(authorization, { elec_acct_config: '{"switch_state":"1"}' }), 'F520')
  assert.equal(resolve({ name: 'file_id' }, { file_type: 'F22' }), 'F22')
  assert.equal(resolve({ name: 'file_id' }, {}), '')
  assert.equal(resolve({ name: 'photo', description: '可用 F02 或 F28' }, {}), '')
  const signer = { fileTypeBySigner: { LEGAL: 'F02', CONTACT: 'F28', OTHER: 'F244' } }
  assert.equal(resolve(signer, { type: 'CONTACT' }), 'F28'); assert.equal(resolve(signer, {}), '')
})

const identityLookupModule = evaluate(fs.readFileSync(path.join(__dirname, '../utils/createIdentityLookup.ts'), 'utf8'), {})
function identityFixture(props, lookup) {
  const { descriptor } = parse(fs.readFileSync(path.join(__dirname, '../components/IdentitySelect/IdentitySelect.vue'), 'utf8'))
  const component = evaluate(compileScript(descriptor, { id: 'identity-select-test' }).content, { vue: Vue, '../../utils/createIdentityLookup': identityLookupModule }).default
  component.render = () => null
  const node = type => ({ type, children: [] })
  const renderer = Vue.createRenderer({ createElement: node, createText: node, createComment: node, setText() {}, setElementText() {}, patchProp() {}, insert(n,p) { p.children.push(n) }, remove() {}, parentNode: () => null, nextSibling: () => null })
  const changes = [], app = renderer.createApp(component, { ...props, 'onUpdate:value': value => changes.push(value) })
  app.provide(identityLookupModule.identityLookupKey, lookup); app.mount(node('root'))
  return { app, state: app._instance.setupState, changes }
}
const flushIdentity = async () => { await new Promise(resolve => setImmediate(resolve)); await Vue.nextTick() }
test('编号下拉使用宿主登录请求，只查询名称和编号', async () => {
  const calls = [], lookup = identityLookupModule.createIdentityLookup({ request: async (...args) => { calls.push(args); return { records: [] } } })
  await lookup({ kind: 'merchant', search: '示例', pageNumber: 1 })
  assert.deepEqual(calls[0][0], { url: '/api/selectOptions', method: 'GET', params: { kind: 'merchant', search: '示例', pageNumber: 1 } })
})
test('编号下拉隔离过期搜索，分页去重，只提交编号并支持清空', async () => {
  const calls = [], { state, app, changes } = identityFixture({ kind: 'application', mchNo: 'M1' }, params => new Promise(resolve => calls.push({ params, resolve })))
  try {
    state.open(true); state.search('新应用'); state.reload(); assert.equal(calls.length, 2)
    calls[1].resolve({ records: [{ value: 'A2', label: '新应用 · A2', state: 1 }], hasMore: true }); await flushIdentity()
    calls[0].resolve({ records: [{ value: 'OLD', label: '旧响应' }] }); await flushIdentity(); assert.deepEqual(state.options.map(row => row.value), ['A2'])
    const event = { target: { scrollHeight: 100, scrollTop: 90, clientHeight: 20 } }; state.scroll(event); state.scroll(event)
    assert.equal(calls.length, 3); assert.equal(calls[2].params.pageNumber, 2); assert.equal(calls[2].params.mchNo, 'M1')
    calls[2].resolve({ records: [{ value: 'A2', label: '新应用' }, { value: 'A3', label: '其他应用' }], hasMore: false }); await flushIdentity()
    assert.deepEqual(state.options.map(row => row.value), ['A2','A3']); state.change('A3'); assert.equal(changes.at(-1), 'A3'); state.change(undefined); assert.equal(changes.at(-1), undefined)
  } finally { app.unmount() }
})
test('编号回显隔离旧请求，商户切换清空应用，加载失败可重试', async () => {
  const calls = [], { state, app, changes } = identityFixture({ kind: 'application', value: 'A1', mchNo: 'M1' }, params => new Promise((resolve,reject) => calls.push({ params, resolve, reject })))
  try {
    assert.equal(calls[0].params.exact, 'A1'); app._instance.props.value = 'A2'; await flushIdentity(); assert.equal(calls[1].params.exact, 'A2')
    calls[1].resolve({ records: [{ value: 'A2', label: '正确回显' }] }); await flushIdentity(); calls[0].resolve({ records: [{ value: 'A1', label: '过期回显' }] }); await flushIdentity(); assert.equal(state.selectedOption.label, '正确回显')
    app._instance.props.mchNo = 'M2'; await flushIdentity(); assert.equal(changes.at(-1), undefined); assert.deepEqual(state.options, [])
    state.open(true); calls[2].reject({ msg: '网络异常，请重试' }); await flushIdentity(); assert.match(state.error, /网络异常/)
    state.reload(); calls[3].resolve({ records: [{ value: 'B1', label: '恢复后应用' }] }); await flushIdentity(); assert.equal(state.error, ''); assert.equal(state.options[0].value, 'B1')
  } finally { app.unmount() }
})

// Development servers may retain the component scanner map; explicit imports must work without it.
test('所有使用编号下拉的页面显式导入组件，不依赖自动扫描注册', () => {
  const files = []
  function walk(dir) { for (const item of fs.readdirSync(dir, { withFileTypes: true })) { const file = path.join(dir, item.name); if (item.isDirectory()) walk(file); else if (file.endsWith('.vue')) files.push(file) } }
  walk(path.resolve('src')); walk(path.join(__dirname, '../components'))
  let count = 0
  for (const file of files) {
    const source = fs.readFileSync(file, 'utf8'); if (!source.includes('<IdentitySelect')) continue
    const { descriptor } = parse(source)
    const compiled = compileScript(descriptor, { id: 'identity-import-check', inlineTemplate: true })
    assert.ok(compiled.bindings.IdentitySelect, `组件未导入：${file}`)
    assert.doesNotMatch(compiled.content, /_resolveComponent\(["']IdentitySelect["']\)/, file)
    count++
  }
  assert.ok(count >= 6)
})

test('应用复用确认冻结目标 AppID，重复点击不重复绑定，也不调用开户提交', async () => {
  const { descriptor } = parse(fs.readFileSync(path.join(__dirname, '../components/applyment/ApplymentPage.vue'), 'utf8'))
  const component = evaluate(compileScript(descriptor, { id: 'applyment-reuse-test' }).content, {
    vue: Vue, '../IdentitySelect/IdentitySelect.vue': { render: () => null }, './ApplymentChannelCard.vue': { render: () => null }, './GroupedApplymentForm.vue': { render: () => null }, './RealNamePanel.vue': { render: () => null }, './ApplymentChannelStatus.vue': { render: () => null }, './ApplymentFields.vue': { render: () => null }, './ApplymentReadOnlyForm.vue': { render: () => null }, './BusinessApplymentForm.vue': { render: () => null }, '../../utils/huifupayBusiness': huifupayBusiness, '../../utils/huifupayRealName': huifupayRealName, '../../utils/huifupayRequiredFields': huifupayRequiredFields, '../JeepayTable/JeepayTable.vue': { render: () => null }, '../JeepayTable/JeepayTableColumns.vue': { render: () => null },
  }).default
  component.render = () => null
  const node = type => ({ type, children: [] }), calls = []; let resolve
  const renderer = Vue.createRenderer({ createElement: node, createText: node, createComment: node, setText() {}, setElementText() {}, patchProp() {}, insert(n,p) { p.children.push(n) }, remove() {}, parentNode: () => null, nextSibling: () => null })
  const api = { reusePreview: async (id, appId) => { calls.push(['preview',id,appId]); return { sourceId:id,sourceAppId:'APP1',targetAppId:appId,sourceVersion:3,expectedDigest:'current-target' } }, reuse: (id,data) => { calls.push(['reuse',id,data]); return new Promise(ok=>resolve=ok) }, create: () => { throw new Error('不得重新开户') }, action: () => { throw new Error('不得提交上游业务') } }
  const oldWindow=global.window;global.window={addEventListener(){},removeEventListener(){}}
  const app=renderer.createApp(component,{api,manager:true,canAccess:()=>true});app.mount(node('root'))
  try {
    const state=app._instance.setupState;state.form.appId='APP2';await state.previewReuse({canReuse:true,sourceId:1});assert.deepEqual(calls[0],['preview',1,'APP2'])
    state.form.appId='CHANGED';const first=state.confirmReuse(),second=state.confirmReuse();state.cancelReuse();assert.ok(state.reusePreview);assert.equal(calls.length,2);assert.equal(calls[1][2].appId,'APP2');assert.equal(calls[1][2].sourceVersion,3);assert.equal(calls[1][2].expectedDigest,'current-target')
    resolve({id:22,appId:'APP2',sourceApplymentId:1,configState:'SUCCESS'});await first;await second;assert.equal(state.detail.id,22);assert.equal(state.detail.appId,'APP2');assert.equal(state.detailTab,'config');assert.equal(state.editing,false);assert.equal(state.reusePreview,null)
  } finally { app.unmount();global.window=oldWindow }
})

test('渠道卡片同时提供新建与复用，当前应用已有记录时只允许继续原申请', () => {
  const { descriptor } = parse(fs.readFileSync(path.join(__dirname, '../components/applyment/ApplymentChannelCard.vue'), 'utf8'))
  const component = evaluate(compileScript(descriptor, { id: 'channel-create-or-reuse', inlineTemplate: true }).content, {
    vue: Vue, '@ant-design/icons-vue': { RightOutlined: { render: () => null } },
  }).default
  const node = type => ({ type, children: [], props: {}, text: '' })
  const renderer = Vue.createRenderer({ createElement: node, createText: text => ({ ...node('text'), text }), createComment: node, setText(n,t) { n.text=t }, setElementText(n,t) { n.text=t }, patchProp(n,k,p,v) { n.props[k]=v }, insert(n,p) { p.children.push(n) }, remove() {}, parentNode: () => null, nextSibling: () => null })
  const Wrapper = { setup(_, { slots }) { return () => Vue.h('wrapper', null, slots.default?.()) } }
  const findLinks = (root, result=[]) => { if(root.type==='a')result.push(root);root.children?.forEach(child=>findLinks(child,result));return result }
  const text = n => n.text + (n.children || []).map(text).join('')
  for (const existing of [false,true]) {
    const events=[], channel={ifCode:'huifupay',ifName:'汇付斗拱',available:!existing,canReuse:true,sourceId:1,existingId:existing?2:undefined}
    const app=renderer.createApp(component,{channel,canView:true,canReuse:true,onSelect:v=>events.push(['select',v]),onReuse:v=>events.push(['reuse',v]),onResume:v=>events.push(['resume',v])})
    app.component('ATooltip',Wrapper);app.component('ABadge',{render:()=>null})
    const root=node('root');app.mount(root)
    try {
      const links=findLinks(root)
      assert.deepEqual(links.map(text).map(t=>t.trim()),existing?['继续原申请']:['新建进件','复用至当前应用'])
      links.forEach(link=>link.props.onClick({preventDefault(){}}))
      assert.deepEqual(events.map(e=>e[0]),existing?['resume']:['select','reuse'])
      assert.equal(events[0][1],existing?2:channel)
    }finally{app.unmount()}
  }
})

test('两步进件依次联动商户、应用、渠道，隔离旧渠道请求并支持失败重试', async () => {
  const { descriptor } = parse(fs.readFileSync(path.join(__dirname, '../components/applyment/ApplymentPage.vue'), 'utf8'))
  const component = evaluate(compileScript(descriptor, { id: 'two-step-applyment' }).content, {
    vue: Vue, '../IdentitySelect/IdentitySelect.vue': { render: () => null }, './ApplymentChannelCard.vue': { render: () => null }, './GroupedApplymentForm.vue': { render: () => null }, './RealNamePanel.vue': { render: () => null }, './ApplymentChannelStatus.vue': { render: () => null }, '../../utils/huifupayRealName': huifupayRealName, './ApplymentFields.vue': { render: () => null }, './ApplymentReadOnlyForm.vue': { render: () => null }, './BusinessApplymentForm.vue': { render: () => null }, '../../utils/huifupayBusiness': huifupayBusiness, '../../utils/huifupayRequiredFields': huifupayRequiredFields, '../JeepayTable/JeepayTable.vue': { render: () => null }, '../JeepayTable/JeepayTableColumns.vue': { render: () => null },
  }).default
  component.render = () => null
  const node = type => ({ type, children: [] })
  const renderer = Vue.createRenderer({ createElement: node, createText: node, createComment: node, setText() {}, setElementText() {}, patchProp() {}, insert(n,p) { p.children.push(n) }, remove() {}, parentNode: () => null, nextSibling: () => null })
  const requests=[]
  const api={apps:async()=>[{appId:'APP1',mchNo:'M1'},{appId:'APP2',mchNo:'M2'}],channels:id=>new Promise(resolve=>requests.push({id,resolve})),schema:async()=>({version:'test'})}
  const oldWindow=global.window;global.window={addEventListener(){},removeEventListener(){}}
  const app=renderer.createApp(component,{api,manager:true,canAccess:()=>true});app.mount(node('root'))
  try {
    const state=app._instance.setupState;await state.create()
    assert.equal(state.wizardItems.length,2);assert.equal(state.formStep,1)
    await state.nextStep();assert.match(state.error,/请选择商户/);assert.equal(state.wizardStep,0)
    state.selectedMerchant='M1';await state.merchantChanged()
    await state.nextStep();assert.match(state.error,/目标应用/)
    state.form.appId='APP2';await state.appChanged();assert.equal(requests.length,0)
    state.form.appId='APP1';const old=state.appChanged();assert.equal(state.channelsLoading,true)
    state.selectedMerchant='M2';await state.merchantChanged();assert.equal(state.form.appId,'');assert.equal(state.form.ifCode,'')
    requests[0].resolve([{ifCode:'stale',available:true}]);await old;assert.deepEqual(state.channels,[])
    state.form.appId='APP2';const current=state.appChanged()
    requests[1].resolve([{ifCode:'huifupay',available:true,canReuse:true}]);await current
    await state.nextStep();assert.equal(state.wizardStep,0);assert.match(state.error,/渠道/)
    state.chooseChannel(state.channels[0]);await state.nextStep();assert.equal(state.wizardStep,1)
    state.wizardStep=0;api.channels=async()=>{throw new Error('网络异常')};await state.appChanged()
    assert.equal(state.form.ifCode,'');assert.equal(state.channelsError,'网络异常');assert.equal(state.channelsLoading,false)
    api.channels=async()=>[{ifCode:'huifupay',available:true}];await state.appChanged();assert.equal(state.channelsError,'');assert.equal(state.channels.length,1)
  }finally{app.unmount();global.window=oldWindow}
})

test('进件 Anchor 在抽屉内定位，全部分组保持挂载，实例锚点互不冲突', async () => {
  const { descriptor } = parse(fs.readFileSync(path.join(__dirname, '../components/applyment/GroupedApplymentForm.vue'), 'utf8'))
  const fieldsProps=[],anchors=[],scrolls=[],focused=[];let contained=true,selector=''
  const drawer={scrollTop:0},target={focus:options=>focused.push(options)}
  const component=evaluate(compileScript(descriptor,{id:'business-anchor',inlineTemplate:true}).content,{
    vue:Vue,'./ApplymentFields.vue':{props:['fields','modelValue'],setup(props){fieldsProps.push(props);return()=>Vue.h('basic-fields')}},
  }).default
  const node=type=>({type,children:[],parent:null,closest:()=>contained?drawer:null,querySelector:value=>{selector=value;return target}})
  const renderer=Vue.createRenderer({createElement:node,createText:node,createComment:node,setText(){},setElementText(){},patchProp(){},insert(n,p,anchor){if(n.parent){const i=n.parent.children.indexOf(n);if(i>=0)n.parent.children.splice(i,1)}n.parent=p;const i=anchor?p.children.indexOf(anchor):-1;if(i<0)p.children.push(n);else p.children.splice(i,0,n)},remove(n){if(n.parent){const i=n.parent.children.indexOf(n);if(i>=0)n.parent.children.splice(i,1)}},parentNode:n=>n.parent,nextSibling:n=>n.parent?.children[n.parent.children.indexOf(n)+1]||null})
  const Wrapper={setup(_, {slots}){return()=>Vue.h('wrapper',null,slots.default?.())}}
  const Anchor={props:['items','getContainer','affix','offsetTop','targetOffset','getCurrentAnchor'],setup(props,{attrs,expose}){anchors.push({props,attrs});expose({scrollTo:href=>scrolls.push(href)});return()=>Vue.h('anchor')}}
  const oldWindow=global.window;const media={matches:true,addEventListener(){},removeEventListener(){}};global.window={matchMedia:()=>media}
  const basic={reg_name:'开户资料'};let shown=0
  const create=()=>{
    const app=renderer.createApp({render:()=>Vue.h(component,{fields:[{name:'reg_name',label:'商户名称',group:'主体资料'},{name:'card_info',label:'结算账户',group:'结算资料'}],modelValue:basic,businessFields:[{name:'agreement_info',label:'协议配置'}]},{business:()=>{shown++;return Vue.h('business-fields')}})})
    for(const name of ['ARow','ACol','ATypographyTitle'])app.component(name,Wrapper)
    app.component('AAnchor',Anchor);app.mount(node('root'));return app
  }
  const app=create();let preview
  try {
    await Vue.nextTick();const anchor=anchors[0]
    assert.deepEqual(anchor.props.items.map(item=>item.title),['主体资料','结算资料','支付业务及协议配置'])
    assert.equal(fieldsProps.length,2);assert.ok(shown>0);assert.ok(fieldsProps.every(props=>props.modelValue===basic))
    assert.equal(anchor.props.getContainer(),drawer);contained=false;assert.equal(anchor.props.getContainer(),global.window);contained=true
    assert.equal(anchor.props.affix,true);assert.equal(anchor.props.targetOffset,16)
    let prevented=0;anchor.attrs.onClick({preventDefault(){prevented++}});assert.equal(prevented,1)
    await app._instance.subTree.component.exposed.locate('请填写：协议配置')
    assert.equal(scrolls[0],anchor.props.items[2].href);assert.match(selector,/agreement_info/);assert.deepEqual(focused,[{preventScroll:true}])
    await app._instance.subTree.component.exposed.locate('请填写商户名称');assert.equal(scrolls[1],anchor.props.items[0].href)
    await app._instance.subTree.component.exposed.locate('缺少必填信息：reg_name');assert.equal(scrolls[2],anchor.props.items[0].href)
    media.matches=false;preview=create();await Vue.nextTick();assert.equal(anchors[1].props.affix,false)
    assert.notEqual(anchors[0].props.items[0].href,anchors[1].props.items[0].href)
    assert.deepEqual(Object.keys(basic),['reg_name'])
  }finally{app.unmount();preview?.unmount();global.window=oldWindow}
})

test('业务表单固定电子协议，按结算主体选择签约人，保留已填写参数和多场景', () => {
  const business={agreement_info:JSON.stringify({agreement_type:'1',agree_begin_date:'20200101',agreement_url:'old',custom:'keep'}),sign_user_info:JSON.stringify({type:'OTHER',name:'原签约人'}),ali_conf_list:JSON.stringify([{pay_scene:'1',fee_rate:'0.38',pay_channel_id:'old-channel'},{pay_scene:'2',fee_rate:'0.60'}]),custom:'keep'}
  const prepared=huifupayBusiness.prepareBusiness(business,{card_info:'{"card_type":"1"}'},false)
  assert.deepEqual(JSON.parse(prepared.agreement_info),{agreement_type:'0'})
  assert.equal(JSON.parse(prepared.sign_user_info).type,'LEGAL');assert.equal(prepared.ali_conf_list,business.ali_conf_list);assert.equal(prepared.custom,'keep');assert.equal(JSON.parse(business.agreement_info).agreement_type,'1')
  assert.deepEqual(huifupayBusiness.signerTypes({card_info:'{"card_type":"0"}'},false),['LEGAL','CONTACT'])
  assert.deepEqual(huifupayBusiness.signerTypes({card_info:'{"card_type":"2"}'},false),['OTHER'])
  assert.deepEqual(huifupayBusiness.signerTypes({},true),['LEGAL'])
  assert.throws(()=>huifupayBusiness.prepareBusiness({agreement_info:'broken'},{},false))
})

test('业务配置只展示当前条件必填字段，个人实名、经办人、金融机构分别联动', () => {
  const definition=name=>huifupayStructured.structuredDefinition(name, false, publishedForm)
  const fields=(name,value,individual=false)=>huifupayBusiness.businessFields(definition(name).fields,name,value,{},individual).map(f=>f.name)
  assert.deepEqual(fields('sign_user_info',{type:'LEGAL'}),['type','mobile_no'])
  assert.deepEqual(fields('sign_user_info',{type:'CONTACT'}),['type','cert_no'])
  assert.deepEqual(fields('sign_user_info',{type:'OTHER'}),['type','name','cert_no','mobile_no'])
  assert.deepEqual(fields('ali_conf_list',{is_check_real_name:'N'}),['pay_scene','fee_rate','is_check_real_name'])
  assert.ok(fields('wx_conf_list',{is_check_real_name:'Y'}).includes('wx_real_name_info'))
  assert.ok(huifupayBusiness.businessFields(definition('wx_conf_list').fields,'wx_conf_list',{fee_rule_id:'1'},{ent_type:'5'},false).some(f=>f.name==='mcc'))
  const real=definition('wx_conf_list').fields.find(f=>f.name==='wx_real_name_info').definition.fields
  const get=(value,individual)=>huifupayBusiness.businessFields(real,'wx_real_name_info',value,{},individual).map(f=>f.name)
  assert.ok(get({},true).includes('micro_biz_type'));assert.ok(!get({},true).includes('cert_type'))
  assert.ok(!get({contact_type:'LEGAL'},false).includes('id_card_number'))
  assert.ok(get({contact_type:'SUPER'},false).includes('id_card_number'))
  assert.ok(get({finance_institution_flag:'true'},false).includes('finance_type'))
  assert.ok(!get({finance_institution_flag:'false'},false).includes('finance_type'))
})

test('展开业务表单提交前校验简称、签约人、支付场景、实名条件，草稿准备不要求填全', () => {
  const model={short_name:'测试',sign_user_info:'{"type":"LEGAL","mobile_no":"13800000000"}',ali_conf_list:'[{"pay_scene":"1","fee_rate":"0.38","is_check_real_name":"N"}]'}
  assert.equal(JSON.parse(huifupayBusiness.validateBusinessForm(model,{},false, publishedForm).agreement_info).agreement_type,'0')
  assert.doesNotThrow(()=>huifupayBusiness.validateBusinessForm({...model,short_name:'一二三四五六七八九十'},{},false, publishedForm))
  assert.throws(()=>huifupayBusiness.validateBusinessForm({...model,short_name:''},{},false, publishedForm),/商户简称/)
  assert.throws(()=>huifupayBusiness.validateBusinessForm({...model,sign_user_info:'{"type":"LEGAL"}'},{},false, publishedForm),/手机号/)
  assert.throws(()=>huifupayBusiness.validateBusinessForm({...model,ali_conf_list:'[{"fee_rate":"0.38"}]'},{},false, publishedForm),/支付场景/)
  assert.throws(()=>huifupayBusiness.validateBusinessForm({...model,ali_conf_list:'[{"pay_scene":"1","fee_rate":"0.38","is_check_real_name":"Y"}]'},{},false, publishedForm),/实名认证/)
  assert.doesNotThrow(()=>huifupayBusiness.prepareBusiness({}, {},true))
})

test('多选场景逐项生成渠道数组，保留默认顺序、独立费率及扩展配置', () => {
  const original=[{pay_scene:'2',fee_rate:'0.60',pay_channel_id:'old'},{pay_scene:'1',fee_rate:'0.38',mcc:'0743'}]
  const selected=huifupayBusiness.selectBusinessScenes(original,['1','2','3'])
  assert.deepEqual(selected.slice(0,2),original);assert.deepEqual(selected[2],{pay_scene:'3',is_check_real_name:'N'})
  assert.equal(selected[0].pay_scene,'2');assert.equal(selected[2].fee_rate,undefined)
  const drafts=new Map([['1',[original[1]]]])
  assert.deepEqual(huifupayBusiness.selectBusinessScenes([original[0]],['2','1'],drafts),original)
  assert.deepEqual(huifupayBusiness.selectBusinessScenes(original,[]),[])
  assert.deepEqual(huifupayBusiness.selectBusinessScenes([{is_check_real_name:'N'}],['1']),[{pay_scene:'1',is_check_real_name:'N'}])
  const unknown={fee_rate:'0.40',custom:'keep'}
  assert.deepEqual(huifupayBusiness.selectBusinessScenes([unknown],[]),[])
})

test('场景复选框回显多场景，取消后再选恢复资料，过期字段更新不写入其他场景', async () => {
  const {descriptor}=parse(fs.readFileSync(path.join(__dirname,'../components/applyment/FlatBusinessField.vue'),'utf8'))
  const component=evaluate(compileScript(descriptor,{id:'scene-checkbox-test'}).content,{
    vue:Vue,'./ApplymentFields.vue':{render:()=>null},'../../utils/huifupayStructured':huifupayStructured,'../../utils/huifupayBusiness':huifupayBusiness,
  }).default
  component.render=()=>null
  const node=type=>({type,children:[]})
  const renderer=Vue.createRenderer({createElement:node,createText:node,createComment:node,setText(){},setElementText(){},patchProp(){},insert(n,p){p.children.push(n)},remove(){},parentNode:()=>null,nextSibling:()=>null})
  const props=Vue.reactive({name:'wx_conf_list',definition:huifupayStructured.structuredDefinition('wx_conf_list', false, publishedForm),modelValue:JSON.stringify([{pay_scene:'5',fee_rate:'0.60',mcc:'0743'},{pay_scene:'2',fee_rate:'0.38',mcc:'5411'}]),basic:{},uploadMaterial(){}})
  const app=renderer.createApp({render:()=>Vue.h(component,{...props,'onUpdate:modelValue':value=>props.modelValue=value})});app.mount(node('root'))
  try {
    const state=app._instance.subTree.component.setupState
    assert.deepEqual(state.selectedScenes,['5','2']);assert.ok(!state.visibleFields(state.entries[0]).some(f=>f.name==='pay_scene'))
    const oldKey=state.entryKey(state.entries[0],0)
    state.selectScenes(['2']);await Vue.nextTick();assert.equal(JSON.parse(props.modelValue)[0].fee_rate,'0.38')
    state.change(oldKey,{pay_scene:'5',fee_rate:'999'});await Vue.nextTick();assert.equal(JSON.parse(props.modelValue)[0].pay_scene,'2')
    state.selectScenes(['2','5','4']);await Vue.nextTick()
    const entries=JSON.parse(props.modelValue);assert.equal(entries[1].fee_rate,'0.60');assert.equal(entries[1].mcc,'0743');assert.equal(entries[2].fee_rate,undefined)
    assert.deepEqual(state.selectedScenes,['2','5','4'])
  }finally{app.unmount()}
})

test('新进件限制微信与支付宝场景，微信商户配置按公众号和小程序联动并校验', () => {
  assert.deepEqual(huifupayBusiness.supportedBusinessScenes('wx_conf_list'),['2','3','4','5'])
  assert.deepEqual(huifupayBusiness.supportedBusinessScenes('ali_conf_list'),['1','2'])
  const business={wx_conf_list:JSON.stringify([{pay_scene:'2',fee_rate:'0.60'},{pay_scene:'5',fee_rate:'0.60'}])}
  const fields=huifupayBusiness.wechatMerchantFields(business, publishedForm)
  assert.ok(fields.some(f=>f.name==='wx_woa_app_id'&&f.required));assert.ok(fields.some(f=>f.name==='wx_applet_app_id'&&f.required))
  assert.ok(fields.some(f=>f.name==='wx_woa_secret'&&f.kind==='password'&&!f.required))
  const config={wx_woa_app_id:'wx1111111111111111',wx_woa_path:'https://merchant.example/pay/',wx_applet_app_id:'wx2222222222222222'}
  assert.doesNotThrow(()=>huifupayBusiness.validateWechatMerchantConfig(config,business, publishedForm))
  assert.throws(()=>huifupayBusiness.validateWechatMerchantConfig({},business, publishedForm),/AppID/)
  assert.throws(()=>huifupayBusiness.validateWechatMerchantConfig({...config,wx_woa_path:'https://merchant.example/pay?token=x'},business, publishedForm),/授权目录/)
  assert.deepEqual(huifupayBusiness.wechatMerchantFields({wx_conf_list:'[{"pay_scene":"3"}]'}, publishedForm).filter(f=>f.required).map(f=>f.name),['wx_applet_app_id'])
  const invalid={short_name:'测试',sign_user_info:'{"type":"LEGAL","mobile_no":"13800000000"}',wx_conf_list:'[{"pay_scene":"1","fee_rate":"0.38","mcc":"5411"}]'}
  assert.throws(()=>huifupayBusiness.validateBusinessForm(invalid,{},false, publishedForm),/仅支持/)
})

test('完整进件 JSON 控制嵌套字段与微信控件，配置缺失不回退为当前模板', () => {
  const schema=JSON.parse(fs.readFileSync(path.join(__dirname,'../../../jeepay/docs/channel/huifupay/applyment-form.json'),'utf8'))
  const business=schema.BUSINESS.find(field=>field.name==='wx_conf_list')
  business.definition.fields.find(field=>field.name==='fee_rate').label='配置中的微信费率'
  const configured=huifupayStructured.structuredDefinition('wx_conf_list',false,schema)
  assert.equal(configured.fields.find(field=>field.name==='fee_rate').label,'配置中的微信费率')
  assert.notEqual(huifupayStructured.structuredDefinition('wx_conf_list', false, publishedForm).fields.find(field=>field.name==='fee_rate').label,'配置中的微信费率')
  const card=schema.ENT.find(field=>field.name==='card_info')
  assert.ok(card.definition.fields.some(field=>field.name==='card_no'))
  const wx=schema.WX_MERCHANT.find(field=>field.name==='wx_woa_app_id');wx.label='配置中的公众号 AppID'
  assert.ok(huifupayBusiness.wechatMerchantFields({wx_conf_list:'[{"pay_scene":"2"}]'},schema).some(field=>field.label==='配置中的公众号 AppID'))
  assert.equal(huifupayStructured.structuredDefinition('nonexistent',false,schema),undefined)
  assert.ok(schema.REALNAME.WX.length>0);assert.ok(schema.REALNAME.ALI.length>0)
})

const complaintUtils = evaluate(fs.readFileSync(path.join(__dirname, '../utils/complaint.ts'), 'utf8'), {})
test('客诉三种来源独立标记，时间可读，微信 Base64 与 HTTPS 凭证分别处理', () => {
  assert.deepEqual(complaintUtils.complaintSources.map(s => s.key), ['WECHAT', 'ALIPAY', 'HOTLINE_400'])
  assert.equal(complaintUtils.channelLabel('HOTLINE_400', '6'), '已回复')
  assert.equal(complaintUtils.channelLabel('ALIPAY', 'A-OVERDUE'), '超时未处理')
  assert.match(complaintUtils.complaintTime(1796739379745), /2026/)
  assert.deepEqual(complaintUtils.complaintMedia({ complaint_media_list: '[{"media_url":"[\\"https://example.com/proof\\"]"}]', attachment_list: '["javascript:alert(1)","https://example.com/proof"]' }), ['https://example.com/proof'])
  assert.match(complaintUtils.pictureData('/9j/AAAA'), /^data:image\/jpeg;base64,/)
  assert.throws(() => complaintUtils.pictureData('<svg onload="alert(1)">'), /格式异常/)
})
test('客诉双端 API 只使用宿主请求和权限范围，举证上传使用独立接口', async () => {
  const { createComplaintApi } = evaluate(fs.readFileSync(path.join(__dirname, '../utils/createComplaintApi.ts'), 'utf8'), {})
  const calls = [], request = { request: async (...args) => { calls.push(args); return {} } }
  const merchant = createComplaintApi(request, '/api/mch/complaints'), manager = createComplaintApi(request, '/api/complaints')
  await merchant.list({ sourceType: 'WECHAT' }); await manager.action(12, 'reply', { requestKey: 'fixed-key', content: '回复' })
  assert.equal(calls[0][0].url, '/api/mch/complaints'); assert.equal(calls[0][0].params.sourceType, 'WECHAT')
  assert.equal(calls[1][0].url, '/api/complaints/12/reply'); assert.equal(calls[1][0].method, 'POST')
  assert.equal(calls[1][0].data.requestKey, 'fixed-key')
})
test('客诉页面隔离迟到的列表和详情响应，失败不会展示成功提示', async () => {
  const { descriptor } = parse(fs.readFileSync(path.join(__dirname, '../components/complaint/ComplaintPage.vue'), 'utf8'))
  const errors = [], successes = []
  const component = evaluate(compileScript(descriptor, { id: 'complaint-test' }).content, {
    vue: Vue, dayjs: appRequire('dayjs'), 'ant-design-vue': { message: { error: m => errors.push(m), success: m => successes.push(m) } },
    '../IdentitySelect/IdentitySelect.vue': { render: () => null }, '../JeepayTable/JeepayTable.vue': { render: () => null }, '../../utils/complaint': complaintUtils,
  }).default
  component.render = () => null
  const node = type => ({ type, children: [] })
  const renderer = Vue.createRenderer({ createElement: node, createText: node, createComment: node, setText() {}, setElementText() {}, patchProp() {}, insert(n, p) { p.children.push(n) }, remove() {}, parentNode: () => null, nextSibling: () => null })
  const pending = [], details = []
  const api = { options: async () => ({ enabled: true }), list: params => new Promise(resolve => pending.push({ params, resolve })), detail: id => new Promise(resolve => details.push({ id, resolve })), action: async () => ({ id: 8, state: 'FAILED', errorDesc: '权限未开通' }) }
  const app = renderer.createApp(component, { api, canAccess: () => true, manager: true }); app.mount(node('root'))
  try {
    await new Promise(resolve => setImmediate(resolve)); const state = app._instance.setupState
    state.source = 'ALIPAY'; state.tabChanged(); await Vue.nextTick()
    assert.equal(pending[1].params.sourceType, 'ALIPAY')
    pending[1].resolve({ records: [{ id: 2 }], total: 1 }); await new Promise(resolve => setImmediate(resolve))
    pending[0].resolve({ records: [{ id: 1 }], total: 1 }); await new Promise(resolve => setImmediate(resolve)); assert.equal(state.rows[0].id, 2)
    const first = state.show(1), second = state.show(2); details[1].resolve({ id: 2, sourceType: 'WECHAT' }); await second
    details[0].resolve({ id: 1 }); await first; assert.equal(state.detail.id, 2)
    const action = state.channelAction('reply'); await new Promise(resolve => setImmediate(resolve)); details[2].resolve({ id: 2 }); await action
    assert.equal(successes.length, 0); assert.match(errors.at(-1), /权限未开通/)
  } finally { app.unmount() }
})

test('全新进件不使用静态或旧版表单回退，微信配置必须来自支付接口', () => {
  assert.equal(huifupayStructured.structuredDefinition('wx_conf_list'), undefined)
  assert.throws(() => huifupayBusiness.wechatMerchantFields({ wx_conf_list: '[{"pay_scene":"2"}]' }), /缺少微信商户配置定义/)
})


test('商户业务配置校验采用服务端裁剪后的表单，不要求商户填写运营费率，仍校验微信配置', () => {
  const schema=JSON.parse(JSON.stringify(publishedForm))
  for(const field of schema.BUSINESS) if(['ali_conf_list','wx_conf_list'].includes(field.name)) {
    field.definition.fields=field.definition.fields.filter(f=>!['fee_rate','fee_min_amt','fee_rule_id','pay_channel_id'].includes(f.name))
  }
  const model={short_name:'测试',sign_user_info:'{"type":"LEGAL","mobile_no":"13800000000"}',ali_conf_list:'[{"pay_scene":"2","is_check_real_name":"N"}]'}
  assert.doesNotThrow(()=>huifupayBusiness.validateBusinessForm(model,{},false,schema))
  const invalid={...model,ali_conf_list:'[{"is_check_real_name":"N"}]'}
  assert.throws(()=>huifupayBusiness.validateBusinessForm(invalid,{},false,schema),/支付场景/)
  const wx={wx_conf_list:'[{"pay_scene":"2","is_check_real_name":"N","mcc":"5411"}]'}
  assert.throws(()=>huifupayBusiness.validateWechatMerchantConfig({},wx,schema),/AppID|授权目录/)
})

test('平台审核按送审版本提交，驳回必须填写原因，商户端不能执行审核', async () => {
  const file=path.join(__dirname,'../components/applyment/ApplymentPage.vue')
  const {descriptor}=parse(fs.readFileSync(file,'utf8'))
  const component=evaluate(compileScript(descriptor,{id:'platform-review-test'}).content,{
    vue:Vue,'../IdentitySelect/IdentitySelect.vue':{render:()=>null},'./ApplymentChannelCard.vue':{render:()=>null},'./GroupedApplymentForm.vue':{render:()=>null},'./RealNamePanel.vue':{render:()=>null},'./ApplymentChannelStatus.vue':{render:()=>null},'../../utils/huifupayRealName':huifupayRealName,'./ApplymentFields.vue':{render:()=>null},'./ApplymentReadOnlyForm.vue': { render: () => null }, './BusinessApplymentForm.vue':{render:()=>null},'../../utils/huifupayBusiness':huifupayBusiness,'../../utils/huifupayRequiredFields':huifupayRequiredFields,'../JeepayTable/JeepayTable.vue':{render:()=>null},'../JeepayTable/JeepayTableColumns.vue':{render:()=>null},
  }).default
  component.render=()=>null
  const node=type=>({type,children:[]})
  const renderer=Vue.createRenderer({createElement:node,createText:node,createComment:node,setText(){},setElementText(){},patchProp(){},insert(n,p){p.children.push(n)},remove(){},parentNode:()=>null,nextSibling:()=>null})
  const prior=global.window;global.window={addEventListener(){},removeEventListener(){}}
  try {
    for(const manager of [true,false]) {
      const calls=[]
      const api={detail:async()=>({id:7,appId:'APP1',ifCode:'huifupay',merchantType:'ENT',version:8,reviewState:'PENDING',reviewRevision:3}),schema:async()=>publishedForm,form:async()=>({basic:{short_name:'测试'},business:{sign_user_info:'{"type":"LEGAL","mobile_no":"13800000000"}',ali_conf_list:'[{"pay_scene":"2","fee_rate":"0.60","is_check_real_name":"N"}]'}}),review:async(id,data)=>{calls.push({id,data});return{id,reviewState:data.decision==='APPROVE'?'APPROVED':'REJECTED',version:9}}}
      const app=renderer.createApp(component,{api,manager,canAccess:()=>true});app.mount(node('root'))
      try {
        const state=app._instance.setupState
        await state.openReview(7)
        if(!manager){assert.equal(state.reviewVisible,false);await state.submitReview();assert.equal(calls.length,0);continue}
        assert.equal(state.reviewVisible,true);state.reviewForm.decision='REJECT';await state.submitReview();assert.match(state.error,/驳回原因/);assert.equal(calls.length,0)
        state.reviewForm.reason='请补正';await state.submitReview();assert.equal(calls[0].data.version,8);assert.equal(calls[0].data.reason,'请补正');assert.equal(calls[0].data.business,undefined)
        await state.openReview(7);await state.submitReview();assert.equal(calls[1].data.version,8);assert.equal(calls[1].data.decision,'APPROVE');assert.equal(JSON.parse(calls[1].data.business.ali_conf_list)[0].fee_rate,'0.60')
      }finally{app.unmount()}
    }
  }finally{global.window=prior}
})


test('注册资本按主体类型标记必填并在提交前提示中文名称，草稿和原定义不被改写', () => {
  const field=publishedForm.ENT.find(f=>f.name==='reg_capital')
  assert.equal(field.required,false)
  for(const ent_type of ['2','3','4','6','7']) {
    const model={ent_type}
    const visible=huifupayRequiredFields.requiredApplymentFields([field],model)
    assert.equal(visible[0].required,true)
    assert.throws(()=>huifupayRequiredFields.validateBasicApplyment([field],model),/注册资本/)
    assert.doesNotThrow(()=>huifupayRequiredFields.validateBasicApplyment([field],{ent_type,reg_capital:'10.00'}))
  }
  for(const ent_type of ['1','5','9',1,5,9]) {
    assert.equal(huifupayRequiredFields.requiredApplymentFields([field],{ent_type}).length,0)
    assert.doesNotThrow(()=>huifupayRequiredFields.validateBasicApplyment([field],{ent_type}))
  }
  assert.equal(field.required,false)
})

test('审核入口以服务端实时授权为准，旧会话缺少新权限仍显示，撤权后不可审核', async () => {
  const {descriptor}=parse(fs.readFileSync(path.join(__dirname,'../components/applyment/ApplymentPage.vue'),'utf8'))
  const component=evaluate(compileScript(descriptor,{id:'live-review-access-test'}).content,{
    vue:Vue,'../IdentitySelect/IdentitySelect.vue':{render:()=>null},'./ApplymentChannelCard.vue':{render:()=>null},'./GroupedApplymentForm.vue':{render:()=>null},'./RealNamePanel.vue':{render:()=>null},'./ApplymentChannelStatus.vue':{render:()=>null},'../../utils/huifupayRealName':huifupayRealName,'./ApplymentFields.vue':{render:()=>null},'./ApplymentReadOnlyForm.vue':{render:()=>null},'./BusinessApplymentForm.vue':{render:()=>null},'../../utils/huifupayBusiness':huifupayBusiness,'../../utils/huifupayRequiredFields':huifupayRequiredFields,'../JeepayTable/JeepayTable.vue':{render:()=>null},'../JeepayTable/JeepayTableColumns.vue':{render:()=>null},
  }).default
  component.render=()=>null
  const node=type=>({type,children:[]})
  const renderer=Vue.createRenderer({createElement:node,createText:node,createComment:node,setText(){},setElementText(){},patchProp(){},insert(n,p){p.children.push(n)},remove(){},parentNode:()=>null,nextSibling:()=>null})
  const prior=global.window;global.window={addEventListener(){},removeEventListener(){}}
  try {
    for(const [manager,cached,current] of [[true,false,true],[true,true,false],[false,false,true]]) {
      let calls=0
      const api={reviewAccess:async()=>{calls++;return{canReview:current}}}
      const app=renderer.createApp(component,{api,manager,canAccess:id=>id==='ENT_MCH_APPLYMENT_REVIEW'?cached:false});app.mount(node('root'))
      try {
        await new Promise(resolve=>setImmediate(resolve));await Vue.nextTick()
        const state=app._instance.setupState
        assert.equal(state.can('REVIEW'),manager?current:cached)
        assert.equal(state.canViewForm,manager&&current);assert.equal(state.canViewMaterial,manager&&current)
        assert.equal(calls,manager?1:0)
      }finally{app.unmount()}
    }
  }finally{global.window=prior}
})

test('受控资料使用同一条件字段和业务表单，包含业务锚点且向下传递只读状态', async () => {
  const {descriptor}=parse(fs.readFileSync(path.join(__dirname,'../components/applyment/ApplymentReadOnlyForm.vue'),'utf8'))
  const forms=[],groups=[],business=[]
  const Group={props:['fields','businessFields','modelValue','individual','requiredOnly'],setup(props,{slots}){groups.push({props,readonly:Vue.inject('jeepayApplymentReadOnly',false)});return()=>Vue.h('group',null,slots.business?.())}}
  const Business={props:['schema','basic','modelValue','wxMerchantConfig'],setup(props){business.push(props);return()=>Vue.h('business')}}
  const component=evaluate(compileScript(descriptor,{id:'readonly-form-test',inlineTemplate:true}).content,{vue:Vue,'./GroupedApplymentForm.vue':Group,'./BusinessApplymentForm.vue':Business,'../../utils/huifupayRequiredFields':huifupayRequiredFields}).default
  const node=type=>({type,children:[]})
  const renderer=Vue.createRenderer({createElement:node,createText:node,createComment:node,setText(){},setElementText(){},patchProp(){},insert(n,p){p.children.push(n)},remove(){},parentNode:()=>null,nextSibling:()=>null})
  const schema=JSON.parse(JSON.stringify(publishedForm)),before=JSON.stringify(schema)
  const data={basic:{ent_type:'5',card_info:'{"card_type":"0"}',scene_type:'ONLINE'},business:{agreement_info:'{"agreement_type":"0"}'},wxMerchantConfig:{wx_woa_app_id:'wx1111111111111111'}}
  const app=renderer.createApp(component,{schema,data,applicationId:8,uploadMaterial:()=>{throw new Error('不应上传')}})
  app.component('AForm',{props:['disabled'],setup(props,{slots}){forms.push(props);return()=>Vue.h('form',null,slots.default?.())}})
  app.mount(node('root'))
  try {
    assert.equal(forms[0].disabled,true);assert.equal(groups[0].readonly,true);assert.equal(groups[0].props.requiredOnly,true)
    assert.deepEqual(groups[0].props.fields.map(f=>f.name),huifupayRequiredFields.requiredApplymentFields(schema.ENT,data.basic).map(f=>f.name))
    assert.ok(!groups[0].props.fields.some(f=>['reg_capital','settle_config','cash_config'].includes(f.name)))
    assert.equal(groups[0].props.businessFields,schema.BUSINESS);assert.equal(business[0].modelValue,data.business);assert.equal(business[0].wxMerchantConfig,data.wxMerchantConfig)
    assert.equal(JSON.stringify(schema),before)
  }finally{app.unmount()}
})

test('企业微信始终展示场景适用的 CID 搜索选项，送审可缺省但运营确认不可缺省', () => {
  const definition=huifupayStructured.structuredDefinition('wx_conf_list',false,publishedForm)
  const fields=huifupayBusiness.businessFields(definition.fields,'wx_conf_list',{pay_scene:'4'},{ent_type:'3'})
  const cid=fields.find(f=>f.name==='fee_rule_id')
  assert.ok(cid);assert.equal(cid.required,true);assert.deepEqual(cid.options.map(o=>o.value),['756','796','797']);assert.ok(!fields.some(f=>f.name==='mcc'))
  assert.ok(huifupayEnums.filterEnumOption('756 信息',cid.options[0]));assert.ok(huifupayEnums.filterEnumOption('电商',cid.options[0]))
  const business={wx_conf_list:'[{"pay_scene":"4","mcc":"5734","fee_rate":"0.70"}]'}
  assert.doesNotThrow(()=>huifupayWechatFeeRules.validateWechatFeeRules(business,{ent_type:'3'},false,false))
  assert.throws(()=>huifupayWechatFeeRules.validateWechatFeeRules(business,{ent_type:'3'}),/微信费率规则号/)
  for(const code of ['758','761','999']) assert.throws(()=>huifupayWechatFeeRules.validateWechatFeeRules({wx_conf_list:JSON.stringify([{pay_scene:'4',fee_rule_id:code}])},{ent_type:'3'}),/不适用/)
  assert.doesNotThrow(()=>huifupayWechatFeeRules.validateWechatFeeRules({wx_conf_list:'[{"pay_scene":"4","fee_rule_id":"756"},{"pay_scene":"2","fee_rule_id":"758"}]'},{ent_type:'3'}))
  assert.deepEqual(huifupayWechatFeeRules.wechatFeeRuleOptions({ent_type:'3'},false,'2').map(o=>o.value),['758'])
  assert.deepEqual(huifupayWechatFeeRules.wechatFeeRuleOptions({ent_type:'5'},false,'4').map(o=>o.value),['761','809'])
  assert.doesNotThrow(()=>huifupayWechatFeeRules.validateWechatFeeRules({wx_conf_list:'[{"pay_scene":"2","mcc":"5411"}]'},{ent_type:'5'}))
  assert.ok(!huifupayBusiness.businessFields(definition.fields,'wx_conf_list',{pay_scene:'2'},{ent_type:'5'}).some(f=>f.name==='fee_rule_id'))
})

test('渠道进度分别展示业务开通、申请审核和逐份协议状态', async () => {
  const { descriptor } = parse(fs.readFileSync(path.join(__dirname, '../components/applyment/ApplymentChannelStatus.vue'), 'utf8'))
  const component = evaluate(compileScript(descriptor, { id: 'channel-status', inlineTemplate: true }).content, { vue: Vue }).default
  const { renderToString } = appRequire('@vue/server-renderer')
  const app = Vue.createSSRApp(component, { detail: {
    channelAuditState: 'REVIEWING', products: { WX: 'OPENED', ALI: 'NOT_CONFIRMED' },
    realNameReasons: { WX: ['该主体已注册，请联系管理员授权'] },
    agreements: [{ name: '账户使用承诺书', state: 'PENDING' }, { name: '入网协议', state: 'SIGNED' }],
  }, showAgreements: true })
  app.use(appRequire('ant-design-vue').default)
  const html = await renderToString(app)
  for (const text of ['审核中', '微信业务开通', '已开通', '渠道未返回开通结果', '账户使用承诺书', '待签署', '入网协议', '已签署', '该主体已注册，请联系管理员授权']) assert.ok(html.includes(text), text)
})
