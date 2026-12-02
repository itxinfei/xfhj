/**
 * 作者：心飞为你飞
 * 主页：https://gitee.com/itxinfei
 * 仓库：https://gitee.com/itxinfei/xfhj
 * 描述：演示站假数据层——按 URL 匹配返回本地数据，写接口真改 store 再 commit
 */

import { bootstrap, commit, getState, type SeedCdr, type SeedOutbound, type SeedSeat } from './store'

export interface DemoSeed {
  seats: SeedSeat[]
  cdr: SeedCdr[]
  outbound: SeedOutbound[]
}

/** 演示种子：姓名一律用「演示/体验」标记，数据语义真实（真省市、真业务叫法） */
const SEED: DemoSeed = {
  seats: [
    { id: '1001', seatNo: '8001', name: '王演示', extension: '8001', seatType: 1, status: 1, registered: true, enabled: true, queues: ['售前咨询组'], todayCalls: 18, todayAnswered: 16, todayTalkSeconds: 3720 },
    { id: '1002', seatNo: '8002', name: '李体验', extension: '8002', seatType: 1, status: 2, registered: true, enabled: true, queues: ['售后支持组'], todayCalls: 12, todayAnswered: 11, todayTalkSeconds: 2450 },
    { id: '1003', seatNo: '8003', name: '张接听', extension: '8003', seatType: 1, status: 3, registered: true, enabled: true, queues: ['售前咨询组'], todayCalls: 9, todayAnswered: 8, todayTalkSeconds: 1980 },
    { id: '1004', seatNo: '8004', name: '刘回访', extension: '8004', seatType: 2, status: 0, registered: false, enabled: true, queues: ['回访组'], todayCalls: 0, todayAnswered: 0, todayTalkSeconds: 0 },
    { id: '1005', seatNo: '8005', name: '陈值班', extension: '8005', seatType: 3, status: 4, registered: true, enabled: true, queues: ['夜间值班组'], todayCalls: 5, todayAnswered: 5, todayTalkSeconds: 920 },
  ],
  cdr: [
    { id: '90001', phone: '022-58561234', type: 1, extension: '8001', channelLine: '移动CMCC-Trunk-01', state: 10, hangupState: 1000, hangupUser: '客户', callTime: '2026-12-02 09:12:03', answerTime: '2026-12-02 09:12:18', hangupTime: '2026-12-02 09:18:40', talkSeconds: 382, isAi: false, hasTransfer: false, repeatCount: 0 },
    { id: '90002', phone: '138-0000-1234', type: 2, outType: 21, extension: '8002', channelLine: '联通CUCC-Trunk-02', state: 10, hangupState: 1002, hangupUser: '客户', callTime: '2026-12-02 09:20:11', answerTime: '', hangupTime: '2026-12-02 09:20:41', talkSeconds: 0, isAi: true, hasTransfer: false, repeatCount: 1 },
    { id: '90003', phone: '022-58567890', type: 1, extension: '', channelLine: '移动CMCC-Trunk-01', state: 10, hangupState: 1018, hangupUser: '', callTime: '2026-12-02 09:25:44', answerTime: '', hangupTime: '2026-12-02 09:26:03', talkSeconds: 0, isAi: true, hasTransfer: false, repeatCount: 0 },
    { id: '90004', phone: '139-1111-2222', type: 1, extension: '8003', channelLine: '电信CTCC-Trunk-03', state: 10, hangupState: 1000, hangupUser: '客户', callTime: '2026-12-02 09:31:20', answerTime: '2026-12-02 09:31:35', hangupTime: '2026-12-02 09:34:02', talkSeconds: 147, isAi: false, hasTransfer: true, repeatCount: 0 },
    { id: '90005', phone: '186-3333-4444', type: 3, extension: '8005', channelLine: '内线-WebRTC', state: 10, hangupState: 1000, hangupUser: '坐席', callTime: '2026-12-02 09:40:00', answerTime: '2026-12-02 09:40:05', hangupTime: '2026-12-02 09:41:12', talkSeconds: 67, isAi: false, hasTransfer: false, repeatCount: 0 },
    { id: '90006', phone: '022-58565566', type: 1, extension: '8001', channelLine: '移动CMCC-Trunk-01', state: 10, hangupState: 1000, hangupUser: '客户', callTime: '2026-12-02 09:45:31', answerTime: '2026-12-02 09:45:48', hangupTime: '2026-12-02 09:52:14', talkSeconds: 446, isAi: false, hasTransfer: false, repeatCount: 0 },
    { id: '90007', phone: '137-5555-6666', type: 2, outType: 22, extension: '8004', channelLine: '联通CUCC-Trunk-02', state: 10, hangupState: 1021, hangupUser: '客户', callTime: '2026-12-02 09:50:02', answerTime: '', hangupTime: '2026-12-02 09:50:15', talkSeconds: 0, isAi: false, hasTransfer: false, repeatCount: 0 },
  ],
  outbound: [
    { id: '7001', name: '会员回访-十二月批次', status: 1, totalCallNum: 320, waitCallNum: 118, playedCallNum: 196, playingCallNum: 6, createTime: '2026-12-01 18:00:00' },
    { id: '7002', name: '续费提醒-双周批次', status: 0, totalCallNum: 150, waitCallNum: 150, playedCallNum: 0, playingCallNum: 0, createTime: '2026-12-01 16:30:00' },
    { id: '7003', name: '满意度调研-Q4批次', status: 2, totalCallNum: 88, waitCallNum: 0, playedCallNum: 88, playingCallNum: 0, createTime: '2026-11-28 10:00:00' },
  ],
}

bootstrap(() => SEED)

const S = () => getState()

function now(): string {
  const d = new Date()
  const p = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`
}

/** 按过滤条件切片分页：pageNum/pageSize 缺省给第一页 10 条 */
function pageOf<T>(list: T[], params: Record<string, unknown>): { total: number; list: T[] } {
  const pageNum = Number(params.pageNum ?? 1)
  const pageSize = Number(params.pageSize ?? 10)
  const start = (pageNum - 1) * pageSize
  return { total: list.length, list: list.slice(start, start + pageSize) }
}

function toSeat(s: SeedSeat) {
  return {
    id: s.id,
    seatNo: s.seatNo,
    name: s.name,
    extension: s.extension,
    seatType: s.seatType,
    status: s.status,
    registered: s.registered,
    enabled: s.enabled,
    queues: s.queues,
    todayCalls: s.todayCalls,
    todayAnswered: s.todayAnswered,
    todayTalkSeconds: s.todayTalkSeconds,
    todayAnswerRate: s.todayCalls === 0 ? 0 : Math.round((s.todayAnswered / s.todayCalls) * 100),
    statusName: ['离线', '空闲', '通话中', '小休', '话后处理'][s.status] ?? '离线',
  }
}

function toCdr(c: SeedCdr) {
  return {
    id: c.id,
    phone: c.phone,
    type: c.type,
    outType: c.outType,
    extension: c.extension,
    linkedId: c.id,
    channelLine: c.channelLine,
    state: c.state,
    hangupState: c.hangupState,
    hangupUser: c.hangupUser,
    callTime: c.callTime,
    answerTime: c.answerTime || undefined,
    hangupTime: c.hangupTime,
    talkSeconds: c.talkSeconds,
    isAi: c.isAi,
    hasTransfer: c.hasTransfer,
    repeatCount: c.repeatCount,
    fileId: c.isAi ? undefined : `rec-${c.id}`,
  }
}

function ok(data: unknown) {
  return { data, persisted: true }
}

function miss() {
  return null
}

/** 按 URL + 方法匹配演示数据；返回 null 表示未命中，由调用方兜底 */
export function resolveDemo(
  url: string,
  method: string,
  body: unknown
): { data: unknown; persisted?: boolean } | null {
  const path = url.split('?')[0]
  const params = Object.fromEntries(new URLSearchParams(url.split('?')[1] ?? ''))
  const query = { ...params, ...(body && typeof body === 'object' ? (body as Record<string, unknown>) : {}) }
  const m = method.toLowerCase()

  // ---------- 认证 ----------
  if (path === '/auth/login' && m === 'post') {
    return ok({ accessToken: 'demo-access-token', tokenType: 'jpower', refreshToken: 'demo-refresh-token', expiresIn: 7200 })
  }
  if (path === '/auth/logout' && m === 'get') return ok(true)
  if (path === '/auth/captcha' && m === 'get') {
    return ok({ key: 'demo-captcha-key', image: 'data:image/svg+xml;utf8,<svg xmlns="http://www.w3.org/2000/svg" width="120" height="40"><rect width="120" height="40" fill="%23f4f7fb"/><text x="30" y="27" font-size="20" fill="%23333">8462</text></svg>' })
  }

  // ---------- 工作台聚合 ----------
  if (path === '/seat/page' && m === 'get') {
    let list = S().seats.map(toSeat)
    if (query.status !== undefined) list = list.filter((s) => s.status === Number(query.status))
    if (query.onlineOnly) list = list.filter((s) => s.status !== 0)
    return ok(pageOf(list, query))
  }
  if (path === '/cdr/page' && m === 'get') {
    let list = S().cdr.map(toCdr)
    if (query.type !== undefined) list = list.filter((c) => c.type === Number(query.type))
    if (query.state !== undefined) list = list.filter((c) => c.state === Number(query.state))
    if (query.hangupState !== undefined) list = list.filter((c) => c.hangupState === Number(query.hangupState))
    if (query.phone) list = list.filter((c) => c.phone.includes(String(query.phone)))
    return ok(pageOf(list, query))
  }
  if (path === '/cdr/stats' && m === 'get') {
    const total = S().cdr.length
    const answered = S().cdr.filter((c) => c.talkSeconds > 0).length
    const hourly = Array.from({ length: 24 }, (_, h) => {
      const inHour = S().cdr.filter((c) => Number(c.callTime.slice(11, 13)) === h)
      return { hour: h, total: inHour.length, answered: inHour.filter((c) => c.talkSeconds > 0).length, missed: inHour.filter((c) => c.talkSeconds === 0).length }
    })
    return ok({
      date: '2026-12-02',
      totalCalls: total,
      answeredCalls: answered,
      inboundCalls: S().cdr.filter((c) => c.type === 1).length,
      outboundCalls: S().cdr.filter((c) => c.type === 2).length,
      innerCalls: S().cdr.filter((c) => c.type === 3).length,
      aiCalls: S().cdr.filter((c) => c.isAi).length,
      transferCalls: S().cdr.filter((c) => c.hasTransfer).length,
      answerRate: total === 0 ? 0 : Math.round((answered / total) * 100),
      aiRate: total === 0 ? 0 : Math.round((S().cdr.filter((c) => c.isAi).length / total) * 100),
      avgDurationSeconds: answered === 0 ? 0 : Math.round(S().cdr.reduce((a, c) => a + c.talkSeconds, 0) / answered),
      hourly,
    })
  }
  if (path === '/cdr/report' && m === 'get') {
    const byLine: Record<string, { total: number; answered: number; missed: number; inbound: number; outbound: number; transferred: number; talkSeconds: number }> = {}
    for (const c of S().cdr) {
      const row = byLine[c.channelLine] ?? { total: 0, answered: 0, missed: 0, inbound: 0, outbound: 0, transferred: 0, talkSeconds: 0 }
      row.total++
      if (c.talkSeconds > 0) row.answered++
      else row.missed++
      if (c.type === 1) row.inbound++
      if (c.type === 2) row.outbound++
      if (c.hasTransfer) row.transferred++
      row.talkSeconds += c.talkSeconds
      byLine[c.channelLine] = row
    }
    return ok(
      Object.entries(byLine).map(([key, row]) => ({
        key,
        ...row,
        answerRate: row.total === 0 ? 0 : Math.round((row.answered / row.total) * 100),
        avgSeconds: row.answered === 0 ? 0 : Math.round(row.talkSeconds / row.answered),
      }))
    )
  }
  if (path === '/cdr/export' && m === 'get') return ok(new Blob(['心飞呼叫演示导出样例'], { type: 'application/octet-stream' }))
  if (path.startsWith('/cdr/') && path.endsWith('/recording') && m === 'get') {
    return ok({ url: `demo-recording-${path.split('/')[2]}.wav` })
  }
  if (path.startsWith('/cdr/') && m === 'get' && !path.includes('/')) {
    const detail = S().cdr.find((c) => c.id === path.split('/')[2])
    if (!detail) return miss()
    const base = toCdr(detail)
    return ok({
      ...base,
      messages: detail.isAi
        ? [
            { id: '1', callId: detail.id, type: 0, message: '你好，我想咨询一下会员套餐', createTime: detail.callTime },
            { id: '2', callId: detail.id, type: 1, message: '好的，为您介绍本月会员套餐，包含每月 8 折优惠', createTime: detail.callTime },
          ]
        : [],
      transfers: detail.hasTransfer
        ? [{ id: 't1', callInfoId: detail.id, extension: '8003', queue: '售前咨询组', state: 10, hangupState: 1000, readyTime: detail.callTime, answerTime: detail.answerTime, hangupTime: detail.hangupTime }]
        : [],
      agentName: detail.isAi ? '演示接待智能体' : undefined,
      modelName: detail.isAi ? 'xfhj-model-demo' : undefined,
    })
  }

  if (path === '/model/ai-status' && m === 'get') return ok({ loaded: true, models: [{ name: 'xfhj-model-demo', status: 'ready' }] })
  if (path === '/monitor/realtime' && m === 'get') {
    const summary = {
      total: S().seats.length,
      online: S().seats.filter((s) => s.status !== 0).length,
      devicesOnline: S().seats.filter((s) => s.registered).length,
      idle: S().seats.filter((s) => s.status === 1).length,
      busy: S().seats.filter((s) => s.status === 2).length,
      rest: S().seats.filter((s) => s.status === 3).length,
      afterCall: S().seats.filter((s) => s.status === 4).length,
    }
    const sessions = S().cdr.filter((c) => c.isAi && c.talkSeconds > 0).slice(0, 3).map((c) => ({
      channel: `PJSIP/${c.extension || 'ai'}-${c.id}`,
      agentId: c.extension ? Number(c.extension) : undefined,
      model: 'xfhj-model-demo',
      phase: 'CONVERSING',
      startedAt: c.callTime,
      durationSeconds: c.talkSeconds,
      lastUserText: '好的，我明白了',
    }))
    return ok({
      generatedAt: now(),
      summary,
      seats: S().seats.filter((s) => s.status !== 0).map(toSeat),
      queues: [
        { skillId: '2001', queueName: '售前咨询组', showName: '售前咨询组', members: 2, paused: 0, available: 1 },
        { skillId: '2002', queueName: '售后支持组', showName: '售后支持组', members: 1, paused: 0, available: 0 },
      ],
      sessions,
      sessionCount: sessions.length,
    })
  }
  if (path === '/tenant/current' && m === 'get') {
    return ok({ id: '1', tenantCode: 'DEMO', tenantName: '心飞呼叫 · 演示租户', enabled: 1, seatCount: 5, skillCount: 4, trunkCount: 3, didCount: 12, platform: false, expireTime: 4102444800000 })
  }
  if (path === '/platform/tenant/page' && m === 'get') {
    return ok(pageOf([{ id: '1', tenantCode: 'DEMO', tenantName: '心飞呼叫 · 演示租户', enabled: 1, createTime: '2026-11-01 10:00:00' }], query))
  }

  // ---------- 菜单与权限（system 服务） ----------
  if (path === '/core/function/but/code' && m === 'get') {
    return ok(['XFHJ_CALL_SEAT_OPS', 'XFHJ_CALL_CDR_EXPORT', 'XFHJ_CALL_OUTBOUND_TASK', 'XFHJ_IVR_FLOW_EDIT', 'XFHJ_SYSTEM_USER_ADD'])
  }
  if (path === '/core/function/listMenuTree' && m === 'get') {
    // code 必须与前端静态菜单的 perm 编码一致，否则菜单被收敛逻辑过滤掉
    return ok([
      { id: 'g1', parentId: 0, functionName: '坐席与技能', code: 'XFHJ_CALL_SEAT_OPS', functionType: 1, children: [
        { id: '11', parentId: 'g1', functionName: '坐席管理', code: 'XFHJ_CALL_SEAT_OPS', functionType: 1 },
        { id: '12', parentId: 'g1', functionName: '坐席工作台', code: 'XFHJ_CALL_SEAT_OPS', functionType: 1 },
        { id: '13', parentId: 'g1', functionName: '技能组', code: 'XFHJ_CALL_SEAT_OPS', functionType: 1 },
        { id: '14', parentId: 'g1', functionName: '实时监控', code: 'XFHJ_CALL_SEAT_OPS', functionType: 1 },
      ]},
      { id: 'g2', parentId: 0, functionName: '线路与号码', code: 'XFHJ_CALL_RESOURCE', functionType: 1, children: [
        { id: '21', parentId: 'g2', functionName: '线路管理', code: 'XFHJ_CALL_RESOURCE', functionType: 1 },
        { id: '22', parentId: 'g2', functionName: '号码管理', code: 'XFHJ_CALL_RESOURCE', functionType: 1 },
        { id: '23', parentId: 'g2', functionName: 'DID 归属', code: 'XFHJ_CALL_RESOURCE', functionType: 1 },
        { id: '24', parentId: 'g2', functionName: '语音文件', code: 'XFHJ_CALL_RESOURCE', functionType: 1 },
        { id: '25', parentId: 'g2', functionName: '路由管理', code: 'XFHJ_CALL_RESOURCE', functionType: 1 },
        { id: '26', parentId: 'g2', functionName: '日程管理', code: 'XFHJ_CALL_RESOURCE', functionType: 1 },
      ]},
      { id: 'g3', parentId: 0, functionName: '运营与数据', code: 'XFHJ_CALL_INSIGHT', functionType: 1, children: [
        { id: '31', parentId: 'g3', functionName: '外呼任务', code: 'XFHJ_CALL_INSIGHT', functionType: 1 },
        { id: '32', parentId: 'g3', functionName: '通话记录', code: 'XFHJ_CALL_INSIGHT', functionType: 1 },
        { id: '33', parentId: 'g3', functionName: '通话报表', code: 'XFHJ_CALL_INSIGHT', functionType: 1 },
        { id: '34', parentId: 'g3', functionName: '录音质检', code: 'XFHJ_CALL_INSIGHT', functionType: 1 },
        { id: '35', parentId: 'g3', functionName: '服务评价', code: 'XFHJ_CALL_INSIGHT', functionType: 1 },
        { id: '36', parentId: 'g3', functionName: '工单', code: 'XFHJ_CALL_INSIGHT', functionType: 1 },
        { id: '37', parentId: 'g3', functionName: '客户档案', code: 'XFHJ_CALL_INSIGHT', functionType: 1 },
      ]},
      { id: 'g4', parentId: 0, functionName: 'IVR 编排', code: 'XFHJ_CALL_IVR', functionType: 1, children: [
        { id: '41', parentId: 'g4', functionName: '智能体管理', code: 'XFHJ_CALL_IVR', functionType: 1 },
        { id: '42', parentId: 'g4', functionName: '流程管理', code: 'XFHJ_CALL_IVR', functionType: 1 },
        { id: '43', parentId: 'g4', functionName: '智能体技能', code: 'XFHJ_CALL_IVR', functionType: 1 },
        { id: '44', parentId: 'g4', functionName: '模型配置', code: 'XFHJ_CALL_IVR', functionType: 1 },
        { id: '45', parentId: 'g4', functionName: '知识库', code: 'XFHJ_CALL_IVR', functionType: 1 },
        { id: '46', parentId: 'g4', functionName: '智能体变量', code: 'XFHJ_CALL_IVR', functionType: 1 },
        { id: '47', parentId: 'g4', functionName: '用户画像', code: 'XFHJ_CALL_IVR', functionType: 1 },
      ]},
      { id: 'g5', parentId: 0, functionName: '系统管理', code: 'SYSTEM_USER', functionType: 1, children: [
        { id: '51', parentId: 'g5', functionName: '用户管理', code: 'SYSTEM_USER', functionType: 1 },
        { id: '52', parentId: 'g5', functionName: '角色管理', code: 'SYSTEM_ROLE', functionType: 1 },
        { id: '53', parentId: 'g5', functionName: '菜单权限', code: 'SYSTEM_FUNCTION', functionType: 1 },
        { id: '54', parentId: 'g5', functionName: '组织机构', code: 'SYSTEM_ORG', functionType: 1 },
        { id: '55', parentId: 'g5', functionName: '字典管理', code: 'SYSTEM_DICT', functionType: 1 },
        { id: '56', parentId: 'g5', functionName: '操作日志', code: 'OPERATE_LOG', functionType: 1 },
      ]},
    ])
  }
  if ((path === '/core/user/list' || path === '/core/user/listByRole') && m === 'get') {
    return ok(pageOf(
      [
        { id: '2001', loginId: 'admin', nickName: '王演示', userName: '管理员', orgName: '心飞呼叫科技有限公司' },
        { id: '2002', loginId: 'seat8001', nickName: '王演示', userName: '坐席8001', orgName: '心飞呼叫科技有限公司' },
      ],
      query
    ))
  }

  // ---------- 坐席管理 ----------
  if (path === '/seat' && m === 'post') {
    const b = (body ?? {}) as Record<string, unknown>
    const id = String(Date.now())
    S().seats.push({ id, seatNo: String(b.seatNo ?? ''), name: String(b.name ?? ''), extension: String(b.extension ?? ''), seatType: Number(b.seatType ?? 1), status: 0, registered: false, enabled: true, queues: [], todayCalls: 0, todayAnswered: 0, todayTalkSeconds: 0 })
    commitNow()
    return ok(true)
  }
  if (path === '/seat' && m === 'put') {
    const b = (body ?? {}) as Record<string, unknown>
    const seat = S().seats.find((s) => s.id === String(b.id))
    if (seat) Object.assign(seat, { seatNo: String(b.seatNo ?? seat.seatNo), name: String(b.name ?? seat.name), seatType: Number(b.seatType ?? seat.seatType), enabled: b.enabled !== false })
    commitNow()
    return ok(true)
  }
  if (path.startsWith('/seat/') && m === 'delete') {
    S().seats = S().seats.filter((s) => s.id !== path.split('/')[2])
    commitNow()
    return ok(true)
  }
  if (path.startsWith('/seat/') && path.endsWith('/status')) {
    const seat = S().seats.find((s) => s.id === path.split('/')[2])
    if (seat) seat.status = Number(query.status ?? seat.status)
    commitNow()
    return ok(true)
  }
  if (path.startsWith('/seat/') && (path.endsWith('/extension') || path.endsWith('/bind-extension') || path.endsWith('/reset-password'))) {
    return ok({ extension: '8009', username: '8009', password: 'demo123456', transport: 'UDP' })
  }
  if (path.startsWith('/seat/') && path.endsWith('/unbind-user')) return ok(true)

  // ---------- 坐席工作台 ----------
  if (path === '/seat/workbench/board' && m === 'get') {
    const summary = {
      total: S().seats.length,
      online: S().seats.filter((s) => s.status !== 0).length,
      devicesOnline: S().seats.filter((s) => s.registered).length,
      idle: S().seats.filter((s) => s.status === 1).length,
      busy: S().seats.filter((s) => s.status === 2).length,
      rest: S().seats.filter((s) => s.status === 3).length,
      afterCall: S().seats.filter((s) => s.status === 4).length,
    }
    return ok({ summary, seats: S().seats.map(toSeat), queues: [
      { skillId: '2001', queueName: '售前咨询组', showName: '售前咨询组', members: 2, paused: 0, available: 1 },
      { skillId: '2002', queueName: '售后支持组', showName: '售后支持组', members: 1, paused: 0, available: 0 },
    ] })
  }
  if (path.startsWith('/seat/workbench/') && m === 'post') {
    const seat = S().seats.find((s) => s.id === path.split('/')[3])
    if (seat) {
      if (path.endsWith('/check-in')) seat.status = 1
      if (path.endsWith('/check-out')) seat.status = 0
      if (path.endsWith('/resume')) seat.status = 1
    }
    commitNow()
    return ok(true)
  }
  if (path === '/call-control/live' && m === 'get') {
    return ok([
      { callId: '90004', state: 2, extension: '8003', phone: '139-1111-2222', channel: 'PJSIP/8003-90004', withSeat: true },
    ])
  }
  // call-control 写操作：演示环境统一回成功（通话链路依赖真实 Asterisk，mock 只做状态反馈）
  if (path.startsWith('/call-control/') && m === 'post') return ok(true)
  if (path === '/screen-pop/call' && m === 'get') {
    return ok({ phone: '139-1111-2222', maskedPhone: '139****2222', customer: { name: '演示客户', level: 'VIP', history: '3 次来电，2026-11 有一次咨询套餐' }, lastCalls: S().cdr.filter((c) => c.phone.startsWith('139')).slice(0, 3).map(toCdr) })
  }
  if (path === '/customer/save-from-seat' && m === 'post') return ok(true)
  if (path === '/ticket/create-from-seat' && m === 'post') return ok({ id: 'T' + Date.now(), title: '演示工单' })

  // ---------- 外呼任务 ----------
  if (path === '/outbound/page' && m === 'get') {
    let list = S().outbound
    if (query.status !== undefined) list = list.filter((t) => t.status === Number(query.status))
    return ok(pageOf(list, query))
  }
  if (path.startsWith('/outbound/') && m === 'get' && path.endsWith('/stats')) {
    const t = S().outbound.find((x) => x.id === path.split('/')[2])
    if (!t) return miss()
    return ok({ taskId: t.id, total: t.totalCallNum, wait: t.waitCallNum, played: t.playedCallNum, playing: t.playingCallNum })
  }
  if (path.startsWith('/outbound/') && m === 'get' && !path.includes('/')) {
    const t = S().outbound.find((x) => x.id === path.split('/')[2])
    return ok(t ?? miss())
  }
  if (path === '/outbound' && m === 'post') {
    S().outbound.unshift({ id: String(Date.now()), name: String((body as Record<string, unknown>)?.name ?? '新任务'), status: 0, totalCallNum: 0, waitCallNum: 0, playedCallNum: 0, playingCallNum: 0, createTime: now() })
    commitNow()
    return ok(true)
  }
  if (path === '/outbound' && m === 'put') {
    const b = body as Record<string, unknown>
    const t = S().outbound.find((x) => x.id === String(b.id))
    if (t) t.name = String(b.name ?? t.name)
    commitNow()
    return ok(true)
  }
  if (path.startsWith('/outbound/') && m === 'delete') {
    S().outbound = S().outbound.filter((t) => t.id !== path.split('/')[2])
    commitNow()
    return ok(true)
  }
  if (path.startsWith('/outbound/') && m === 'post' && path.endsWith('/start')) {
    const t = S().outbound.find((x) => x.id === path.split('/')[2])
    if (t) { t.status = 1; t.waitCallNum = 10; t.playingCallNum = 2 }
    commitNow()
    return ok(true)
  }
  if (path.startsWith('/outbound/') && m === 'post' && path.endsWith('/pause')) {
    const t = S().outbound.find((x) => x.id === path.split('/')[2])
    if (t) { t.status = 0; t.playingCallNum = 0 }
    commitNow()
    return ok(true)
  }
  if (path.startsWith('/outbound/') && m === 'post' && path.endsWith('/finish')) {
    const t = S().outbound.find((x) => x.id === path.split('/')[2])
    if (t) t.status = 2
    commitNow()
    return ok(true)
  }
  if (path === '/outbound/route/list' && m === 'get') {
    return ok([{ id: 'r1', routeCode: 'RT-001', routeName: '默认路由-先技能组后人工' }, { id: 'r2', routeCode: 'RT-002', routeName: '夜间路由-值班组' }])
  }
  if (path === '/outbound/trunk/list' && m === 'get') {
    return ok([{ id: 't301', name: '移动CMCC-Trunk-01', lineNumber: '022-58560001', trunkType: 1, enabled: true }, { id: 't302', name: '联通CUCC-Trunk-02', lineNumber: '022-58560002', trunkType: 1, enabled: true }])
  }
  if (path.startsWith('/outbound/') && path.includes('/phones') && m === 'get') {
    const phones = ['138-0000-1234', '139-1111-2222', '137-5555-6666', '186-3333-4444', '135-2222-3333'].map((phone, i) => ({
      id: 'p' + i, taskId: path.split('/')[2], phone, status: i === 2 ? 2 : 1, callResult: 1000, callTime: '2026-12-02 09:20:00', count: 1,
    }))
    return ok(pageOf(phones, query))
  }
  if (path.startsWith('/outbound/') && path.includes('/phones') && m === 'post') return ok(10)
  if (path.startsWith('/outbound/') && path.split('/').pop() !== 'phones' && m === 'delete') return ok(true)

  // ---------- 技能组 / 线路 / 号码 / DID / 路由 / IVR（只读统计） ----------
  if (path === '/skill/page' && m === 'get') {
    return ok(pageOf([
      { id: '2001', name: '售前咨询组', members: 2, maxWait: 3, strategy: ' longest-wait' },
      { id: '2002', name: '售后支持组', members: 1, maxWait: 5, strategy: 'round-robin' },
    ], query))
  }
  if (path === '/skill/list' && m === 'get') {
    return ok([{ id: '2001', name: '售前咨询组' }, { id: '2002', name: '售后支持组' }, { id: '2003', name: '回访组' }])
  }
  if (path === '/skill/2001/seats' && m === 'get') {
    return ok(S().seats.filter((s) => s.queues.includes('售前咨询组')).map((s) => ({ id: s.id, name: s.name })))
  }
  if (path.startsWith('/skill/') && m === 'post' && path.endsWith('/seats')) return ok(true)
  if (path.startsWith('/skill/') && m === 'delete') return ok(true)
  if (path === '/trunk/page' && m === 'get') {
    return ok(pageOf([
      { id: 't301', name: '移动CMCC-Trunk-01', lineNumber: '022-58560001', trunkType: 1, enabled: true, status: 1, maxChannels: 30, currentChannels: 18 },
      { id: 't302', name: '联通CUCC-Trunk-02', lineNumber: '022-58560002', trunkType: 1, enabled: true, status: 1, maxChannels: 20, currentChannels: 7 },
      { id: 't303', name: '电信CTCC-Trunk-03', lineNumber: '022-58560003', trunkType: 1, enabled: false, status: 0, maxChannels: 20, currentChannels: 0 },
    ], query))
  }
  if (path === '/number/page' && m === 'get') {
    return ok(pageOf([
      { id: 'n001', number: '022-58561234', displayNumber: '58561234', type: 1, trunkId: 't301', enabled: true },
      { id: 'n002', number: '022-58567890', displayNumber: '58567890', type: 1, trunkId: 't302', enabled: true },
    ], query))
  }
  if (path === '/did/page' && m === 'get') {
    return ok(pageOf([
      { id: 'd001', did: '02258561234', area: '天津', carrier: '移动', direction: 'inbound', enabled: true },
      { id: 'd002', did: '02258567890', area: '天津', carrier: '联通', direction: 'outbound', enabled: true },
    ], query))
  }
  if (path === '/route/page' && m === 'get') {
    return ok(pageOf([
      { id: 'r1', name: '默认路由-先技能组后人工', code: 'RT-001', priority: 1, enabled: true },
      { id: 'r2', name: '夜间路由-值班组', code: 'RT-002', priority: 2, enabled: true },
    ], query))
  }
  if (path === '/ivr-flow/page' && m === 'get') {
    return ok(pageOf([
      { id: 'f1', name: '会员咨询流程', version: 3, status: 1, updatedAt: '2026-11-28 14:20:00' },
      { id: 'f2', name: '售后报修流程', version: 2, status: 1, updatedAt: '2026-11-25 09:10:00' },
    ], query))
  }

  return miss()
}

/** store 变更后立即落盘（演示写接口必须真改 state，参照总纲 8.3 第二条） */
function commitNow(): void {
  commit()
}
