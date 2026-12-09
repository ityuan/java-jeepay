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
const huifupayStructured = evaluate(fs.readFileSync(path.join(__dirname, '../utils/huifupayStructured.ts'), 'utf8'), {
  './huifupayOptions': huifupayOptions,
  '../data/huifupay-structured-fields.json': JSON.parse(fs.readFileSync(path.join(__dirname, '../data/huifupay-structured-fields.json'), 'utf8')),
})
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
  const component = evaluate(compileScript(descriptor, { id: 'realname-panel-test' }).content, { vue: Vue, './ApplymentFields.vue': { render: () => null }, '../../utils/huifupayRealName': huifupayRealName }).default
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
  const sql = fs.readFileSync(path.join(__dirname, '../../../jeepay/docs/sql/channel-huifupay.sql'), 'utf8')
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
    vue: Vue, './RealNamePanel.vue': { render: () => null }, '../../utils/huifupayRealName': huifupayRealName, './ApplymentFields.vue': { render: () => null }, '../../utils/huifupayRequiredFields': huifupayRequiredFields,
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
        list: async () => ({ records: [], total: 0 }), apps: async () => [{ appId: 'APP2', appName: '应用二' }],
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
        await state.create(); assert.equal(state.form.appId, 'APP2')
        await state.save(); assert.equal(saves[0].appId, 'APP2'); assert.equal(saves[0].schemaVersion, 'test-v1')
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
    vue: Vue, '../../utils/huifupayMaterials': huifupayMaterials, '../../utils/huifupayEnums': huifupayEnums, './SettlementCard.vue': { render: () => null }, './StructuredField.vue': { render: () => null }, './BranchSelect.vue': { render: () => null }, '../../utils/huifupayBranches': huifupayBranches, '../../utils/huifupayStructured': huifupayStructured, './MaterialImage.vue': { render: () => null }, '../../utils/huifupayOptions': huifupayOptions, './AreaSelect.vue': { render: () => null }, '../../utils/huifupayAreas': huifupayAreas,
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
    for (const name of ['ASpace', 'AButton', 'AUpload', 'ATypographyText', 'ATypographyParagraph', 'ASelect', 'ATextarea', 'ADatePicker']) app.component(name, Wrapper)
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
    vue: Vue, '../../utils/huifupayMaterials': huifupayMaterials, '../../utils/huifupayEnums': huifupayEnums, './SettlementCard.vue': { render: () => null }, './StructuredField.vue': { render: () => null }, './BranchSelect.vue': { render: () => null }, '../../utils/huifupayBranches': huifupayBranches, '../../utils/huifupayStructured': huifupayStructured, './MaterialImage.vue': { render: () => null }, '../../utils/huifupayOptions': huifupayOptions, './AreaSelect.vue': { render: () => null }, '../../utils/huifupayAreas': huifupayAreas,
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
  for (const name of ['ATypographyText', 'ATypographyParagraph', 'ASelect', 'ATextarea', 'ADatePicker']) app.component(name, Wrapper)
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
    const field = huifupayStructured.structuredDefinition(name).fields.find(field => field.name === 'mcc')
    const selectable = huifupayEnums.getFieldEnumOptions(field, 'LEGACY-CODE')
    assert.equal(selectable.length, 366)
    assert.equal(selectable.find(option => option.value === '0742').label, veterinary.label)
    assert.deepEqual(selectable.at(-1), { value: 'LEGACY-CODE', label: '原编码（LEGACY-CODE）' })
    assert.equal(huifupayEnums.getFieldEnumOptions(field).length, 365)
  }
  assert.equal(huifupayOptions.huifupayMccOptions.length, 444)
  assert.equal(huifupayStructured.structuredDefinition('card_info').fields.some(field => field.options === options), false)
})

test('进件行业和经营类型下拉正确回显及提交字符串编码，搜索与清空不修改其他字段', async () => {
  const { descriptor } = parse(fs.readFileSync(path.join(__dirname, '../components/applyment/ApplymentFields.vue'), 'utf8'))
  const component = evaluate(compileScript(descriptor, { id: 'applyment-industry-test', inlineTemplate: true }).content, {
    vue: Vue, '../../utils/huifupayMaterials': huifupayMaterials, '../../utils/huifupayEnums': huifupayEnums, './SettlementCard.vue': { render: () => null }, './StructuredField.vue': { render: () => null }, './BranchSelect.vue': { render: () => null }, '../../utils/huifupayBranches': huifupayBranches, '../../utils/huifupayStructured': huifupayStructured, './MaterialImage.vue': { render: () => null }, '../../utils/huifupayOptions': huifupayOptions, './AreaSelect.vue': { render: () => null }, '../../utils/huifupayAreas': huifupayAreas,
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
  for (const name of ['ARow', 'ACol', 'AFormItem', 'ASpace', 'AInput', 'AButton', 'AUpload', 'ATypographyText', 'ATypographyParagraph', 'ATextarea', 'ADatePicker']) app.component(name, Wrapper)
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
    vue: Vue, './RealNamePanel.vue': { render: () => null }, '../../utils/huifupayRealName': huifupayRealName, './ApplymentFields.vue': { render: () => null }, '../../utils/huifupayRequiredFields': huifupayRequiredFields, '../JeepayTable/JeepayTable.vue': { render: () => null }, '../JeepayTable/JeepayTableColumns.vue': { render: () => null },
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
    vue: Vue, '../../utils/huifupayMaterials': huifupayMaterials, '../../utils/huifupayEnums': huifupayEnums, './SettlementCard.vue': { render: () => null }, './StructuredField.vue': { render: () => null }, './BranchSelect.vue': { render: () => null }, '../../utils/huifupayBranches': huifupayBranches, '../../utils/huifupayStructured': huifupayStructured, './MaterialImage.vue': { render: () => null }, '../../utils/huifupayOptions': huifupayOptions, './AreaSelect.vue': { render: () => null }, '../../utils/huifupayAreas': huifupayAreas,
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
    vue: Vue, '../../utils/huifupayRequiredFields': huifupayRequiredFields, './AreaSelect.vue': Area, './BranchSelect.vue': Branch, './StructuredField.vue': { render: () => null }, '../../utils/huifupayStructured': huifupayStructured, '../../utils/huifupayAreas': huifupayAreas, '../../utils/huifupayBranches': huifupayBranches,
  }).default
  const node = type => ({ type, children: [], parent: null })
  const renderer = Vue.createRenderer({ createElement: node, createText: node, createComment: node, setText() {}, setElementText() {}, patchProp() {}, insert(n, p, anchor) { if (n.parent) n.parent.children.splice(n.parent.children.indexOf(n), 1); const i = anchor ? p.children.indexOf(anchor) : -1; if (i < 0) p.children.push(n); else p.children.splice(i, 0, n); n.parent = p }, remove(n) { if (n.parent) { n.parent.children.splice(n.parent.children.indexOf(n), 1); n.parent = null } }, parentNode: n => n.parent, nextSibling: n => n?.parent?.children[n.parent.children.indexOf(n) + 1] || null })
  const Wrapper = Vue.defineComponent({ setup(_, { slots }) { return () => Vue.h('wrapper', null, slots.default?.()) } })
  const original = JSON.stringify({ card_type: '0', card_no: '原卡号', prov_id: '110000', area_id: '110100', cert_no: '高级资料保留' })
  const model = Vue.ref(original)
  const app = renderer.createApp({ render: () => Vue.h(component, { modelValue: model.value, 'onUpdate:modelValue': value => model.value = value }) })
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
    vue: Vue, '../../utils/huifupayMaterials': huifupayMaterials, '../../utils/huifupayEnums': huifupayEnums, './SettlementCard.vue': { render: () => null }, './StructuredField.vue': { render: () => null }, './BranchSelect.vue': { render: () => null }, '../../utils/huifupayBranches': huifupayBranches, '../../utils/huifupayStructured': huifupayStructured, './MaterialImage.vue': { render: () => null }, './AreaSelect.vue': { render: () => null }, '../../utils/huifupayOptions': huifupayOptions, '../../utils/huifupayAreas': huifupayAreas,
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
  for (const name of ['ARow', 'ACol', 'AFormItem', 'ASpace', 'AInput', 'AButton', 'AUpload', 'ATypographyText', 'ATypographyParagraph', 'ASelect', 'ATextarea']) app.component(name, Wrapper)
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
  const { structuredDefinition: definition, parseStructured: parseValue, serializeStructured: serialize } = huifupayStructured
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
  const component = evaluate(compileScript(descriptor, { id: 'structured-array-test' }).content, { vue: Vue, './RealNamePanel.vue': { render: () => null }, '../../utils/huifupayRealName': huifupayRealName, './ApplymentFields.vue': { render: () => null }, '../../utils/huifupayRequiredFields': huifupayRequiredFields, '../../utils/huifupayStructured': huifupayStructured }).default
  component.render = () => null
  const node = type => ({ type, children: [] })
  const renderer = Vue.createRenderer({ createElement: node, createText: node, createComment: node, setText() {}, setElementText() {}, patchProp() {}, insert(n, p) { p.children.push(n) }, remove() {}, parentNode: () => null, nextSibling: () => null })
  const model = Vue.ref('[{"bo_name":"第一位","future":"保留"},{"bo_name":"第二位"}]')
  const app = renderer.createApp({ render: () => Vue.h(component, { definition: huifupayStructured.structuredDefinition('beneficiary_info'), modelValue: model.value, uploadMaterial() {}, 'onUpdate:modelValue': value => model.value = value }) })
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
  const definitions = huifupayStructured.structuredDefinition('card_info').fields
  const publicNames = visible(definitions, { card_type: '0' }).map(f => f.name)
  assert(publicNames.includes('branch_code')); assert(!publicNames.includes('cert_type')); assert(!publicNames.includes('is_settle_default')); assert(!publicNames.includes('branch_name'))
  const privateNames = visible(definitions, { card_type: '1', cert_validity_type: '1' }).map(f => f.name)
  assert(privateNames.includes('cert_type')); assert(privateNames.includes('cert_no')); assert(privateNames.includes('cert_validity_type'))
  assert(!privateNames.includes('branch_code')); assert(!privateNames.includes('cert_end_date'))
  const personal = visible(huifupayStructured.structuredDefinition('card_info', true).fields, { card_type: '1', cert_validity_type: '0' }, true).map(f => f.name)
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
  const saved = options({ name: 'legal_cert_type' }, 'legacy')
  assert.equal(saved.at(-1).value, 'legacy'); assert.equal(natural.length, 15)
  const shareholder = huifupayStructured.structuredDefinition('share_holder_info_list').fields.find(f => f.name === 'cert_type')
  assert(options(shareholder).some(o => o.value === '12' && o.label === '营业执照'))
  assert(!options(shareholder).some(o => o.value === '13'))
  const ali = huifupayStructured.structuredDefinition('ali_conf_list').fields
  const wx = huifupayStructured.structuredDefinition('wx_conf_list').fields
  assert.equal(options(ali.find(f => f.name === 'pay_scene')).find(o => o.value === '1').label, '线下扫码')
  assert.equal(options(wx.find(f => f.name === 'pay_scene')).find(o => o.value === '1').label, '线下反扫')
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
    vue: Vue, '../../utils/huifupayMaterials': huifupayMaterials, '../../utils/huifupayEnums': huifupayEnums, './SettlementCard.vue': { render: () => null }, './StructuredField.vue': { render: () => null }, './BranchSelect.vue': { render: () => null }, '../../utils/huifupayBranches': huifupayBranches, '../../utils/huifupayStructured': huifupayStructured, './MaterialImage.vue': { render: () => null }, './AreaSelect.vue': { render: () => null }, '../../utils/huifupayOptions': huifupayOptions, '../../utils/huifupayAreas': huifupayAreas,
  }).default
  const node = type => ({ type, children: [], parent: null })
  const renderer = Vue.createRenderer({ createElement: node, createText: node, createComment: node, setText() {}, setElementText() {}, patchProp() {}, insert(n, p) { p.children.push(n); n.parent = p }, remove() {}, parentNode: n => n.parent, nextSibling: () => null })
  const Wrapper = Vue.defineComponent({ setup(_, { slots }) { return () => Vue.h('wrapper', null, slots.default?.()) } })
  let picker
  const Select = Vue.defineComponent({ props: { value: String, options: Array, showSearch: Boolean, filterOption: Function }, emits: ['update:value'], setup(props, { emit }) { picker = { props, emit }; return () => Vue.h('select') } })
  const original = Object.freeze({ legal_cert_type: '01', reg_name: '原名称' }), model = Vue.ref(original)
  const app = renderer.createApp({ render: () => Vue.h(component, { fields: [{ name: 'legal_cert_type', label: '法人证件类型', kind: 'text' }], modelValue: model.value, uploadMaterial() {}, 'onUpdate:modelValue': value => model.value = value }) })
  for (const name of ['ARow', 'ACol', 'AFormItem', 'ASpace', 'AInput', 'AButton', 'AUpload', 'ATypographyText', 'ATypographyParagraph', 'ATextarea', 'ADatePicker']) app.component(name, Wrapper)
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
