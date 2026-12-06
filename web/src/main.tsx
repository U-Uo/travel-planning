import { useEffect, useRef, useState, type FormEvent } from 'react'
import { createRoot } from 'react-dom/client'
import ReactMarkdown from 'react-markdown'
import { MOCK_ITINERARY, USE_MOCK, cancelPlanning, chatPlanning, confirmPreference, getPlanningSession, getRuntimeGraph, resumePlanning, revisePlanning, rollbackPlanning, startPlanning, type PlanningChatResponse, type PlanningConversationTurn, type PlanningStreamEvent, type PlanResult, type RuntimeGraphDefinition, type VersionSummary } from './requestPlan'
import RuntimeGraph from './RuntimeGraph'
import 'virtual:tailwind.css'

const META = { chapter: 6, model: 'deepseek-flash' }

type FormValues = { origin: string; destination: string; departureDate: string; days: string; budget: string; maxNightlyPrice: string; preferences: string; maxRounds: string; mustVisit: string }
type PageState =
  | { kind: 'idle' }
  | { kind: 'loading'; request: string; sessionId?: string; cancelling?: boolean }
  | { kind: 'done'; markdown: string; model: string; elapsedMs: number; request: string; result: PlanResult; sessionId?: string; versions?: VersionSummary[]; activeVersion?: number | null }
  | { kind: 'error'; message: string }

function buildRequest(values: FormValues): string {
  const preference = values.preferences.trim()
  const hotelLimit = Number(values.maxNightlyPrice) === 0 ? '酒店每晚不限价' : `酒店每晚最高${values.maxNightlyPrice}元`
  return `请为我规划一趟从${values.origin.trim()}前往${values.destination.trim()}的旅行，${values.departureDate}出发，共${values.days}天，总预算${values.budget}元，${hotelLimit}${preference ? `，偏好${preference}` : ''}。请查询航班、酒店、景点和每天的天气事实后按天安排行程。`
}

function sameEvent(left: PlanningStreamEvent, right: PlanningStreamEvent): boolean {
  return left.round === right.round && left.type === right.type && left.message === right.message
    && left.elapsedMs === right.elapsedMs && left.model === right.model
    && left.passed === right.passed && left.problemsCount === right.problemsCount
    && left.action === right.action && left.echo === right.echo
    && left.preferenceId === right.preferenceId && left.preferenceState === right.preferenceState
}

function mergeTimeline(snapshotEvents: PlanningStreamEvent[], liveEvents: PlanningStreamEvent[]): PlanningStreamEvent[] {
  const snapshot = snapshotEvents.filter((item) => item.type !== 'HEARTBEAT')
  if (liveEvents.length === 0) return snapshot
  const commonPrefix = Math.min(snapshot.length, liveEvents.length)
  if (Array.from({ length: commonPrefix }, (_, index) => sameEvent(snapshot[index], liveEvents[index])).every(Boolean)) {
    return snapshot.length >= liveEvents.length ? snapshot : liveEvents
  }
  for (let overlap = Math.min(snapshot.length, liveEvents.length); overlap > 0; overlap -= 1) {
    const matches = Array.from({ length: overlap }, (_, index) =>
      sameEvent(snapshot[snapshot.length - overlap + index], liveEvents[index])).every(Boolean)
    if (matches) return [...snapshot, ...liveEvents.slice(overlap)]
  }
  return snapshot
}

function App() {
  const [meta, setMeta] = useState(META)
  const [metaError, setMetaError] = useState(false)
  const [form, setForm] = useState<FormValues>({ origin: '北京', destination: '杭州', departureDate: '2026-10-01', days: '3', budget: '5000', maxNightlyPrice: '600', preferences: '西湖、文化景点、节奏均衡', maxRounds: '3', mustVisit: '灵隐寺' })
  const [state, setState] = useState<PageState>({ kind: 'idle' })
  const [validation, setValidation] = useState('')
  const [simulateFailure, setSimulateFailure] = useState(false)
  const [timeline, setTimeline] = useState<PlanningStreamEvent[]>([])
  const [actionMessage, setActionMessage] = useState('')
  const [chatInput, setChatInput] = useState('')
  const [chatResponse, setChatResponse] = useState<PlanningChatResponse | null>(null)
  const [chatSending, setChatSending] = useState(false)
  const [chatError, setChatError] = useState('')
  const [conversationHistory, setConversationHistory] = useState<PlanningConversationTurn[]>([])
  const [eventStreamOpen, setEventStreamOpen] = useState(false)
  const [runtimeGraph, setRuntimeGraph] = useState<RuntimeGraphDefinition | null>(null)
  const [graphError, setGraphError] = useState('')
  const [cancelAccepted, setCancelAccepted] = useState(false)
  const requestId = useRef(0)
  const eventSource = useRef<EventSource | null>(null)

  useEffect(() => {
    if (USE_MOCK) return
    const controller = new AbortController()
    fetch('/api/meta', { signal: controller.signal })
      .then((response) => {
        if (!response.ok) throw new Error(`HTTP ${response.status}`)
        return response.json() as Promise<{ chapter: number; model: string }>
      })
      .then(setMeta)
      .catch((reason: unknown) => {
        if (reason instanceof Error && reason.name === 'AbortError') return
        setMetaError(true)
      })
    return () => controller.abort()
  }, [])

  useEffect(() => () => eventSource.current?.close(), [])

  useEffect(() => {
    const controller = new AbortController()
    getRuntimeGraph(controller.signal)
      .then(setRuntimeGraph)
      .catch((reason: unknown) => {
        if (reason instanceof Error && reason.name === 'AbortError') return
        setGraphError(reason instanceof Error ? reason.message : '运行时图加载失败')
      })
    return () => controller.abort()
  }, [])

  function preview(kind: PageState['kind']) {
    requestId.current += 1
    eventSource.current?.close()
    setTimeline([])
    setConversationHistory([])
    setCancelAccepted(false)
    setValidation('')
    if (kind === 'idle') setState({ kind })
    if (kind === 'loading') setState({ kind, request: '预览中的旅行规划请求' })
    if (kind === 'done') setState({ kind, markdown: MOCK_ITINERARY, model: META.model, elapsedMs: 1500, request: '预览中的旅行规划请求', result: { tripPlan: null, answer: MOCK_ITINERARY, model: META.model, elapsedMs: 1500, status: 'COMPLETED', reason: '基础交付契约已通过', roundsUsed: 1, problems: [], constraintChecks: [], roundSnapshots: [], events: [], terminalState: 'SUCCESS', stopReport: null } })
    if (kind === 'error') setState({ kind, message: '模拟行程生成失败，请重试' })
  }

  async function watchSession(sessionId: string, request: string, currentRequestId: number) {
    const applySnapshot = async () => {
      const snapshot = await getPlanningSession(sessionId)
      if (currentRequestId !== requestId.current) return
      setTimeline((current) => mergeTimeline(snapshot.events, current))
      setConversationHistory(snapshot.conversationHistory ?? [])
      if ((snapshot.state === 'CLOSED' || snapshot.state === 'AWAITING_USER') && snapshot.result) {
        if (snapshot.state === 'CLOSED') eventSource.current?.close()
        setState({ kind: 'done', markdown: snapshot.result.answer, model: snapshot.result.model,
          elapsedMs: snapshot.result.elapsedMs, request, result: snapshot.result, sessionId,
          versions: snapshot.versions, activeVersion: snapshot.activeVersion })
      } else if (snapshot.state === 'CLOSED' && snapshot.error) {
        eventSource.current?.close()
        setState({ kind: 'error', message: snapshot.error.message })
      }
    }
    if (USE_MOCK) return applySnapshot()
    const source = new EventSource(`/api/plan/${encodeURIComponent(sessionId)}/events`)
    eventSource.current = source
    void applySnapshot().catch(() => undefined)
    source.onopen = () => { void applySnapshot().catch(() => undefined) }
    source.onmessage = (message) => {
      try {
        const next = JSON.parse(message.data) as PlanningStreamEvent
        if (next.type !== 'HEARTBEAT') setTimeline((current) => [...current, next])
        if (next.type === 'PLANNING_FINISHED' || next.type === 'AWAITING_USER' || next.type === 'CANCELLED') void applySnapshot()
      } catch { /* 丢弃无法解析的公网事件，业务任务继续运行。 */ }
    }
    source.onerror = () => { void applySnapshot().catch(() => undefined) }
  }

  async function cancelCurrent() {
    if (state.kind !== 'loading' || !state.sessionId) return
    try {
      const response = await cancelPlanning(state.sessionId)
      setState({ ...state, cancelling: true })
      setCancelAccepted(true)
      setActionMessage(response.message)
    } catch (reason) {
      setActionMessage(reason instanceof Error ? reason.message : '取消请求失败')
    }
  }

  async function reviseCurrent() {
    if (state.kind !== 'done' || !state.sessionId) return
    const currentRequestId = ++requestId.current
    const request = buildRequest(form)
    try {
      const response = await revisePlanning(state.sessionId, {
        origin: form.origin.trim(), destination: form.destination.trim(), startDate: form.departureDate,
        days: Number(form.days), budget: Number(form.budget), maxHotelPrice: Number(form.maxNightlyPrice),
        preferences: form.preferences.trim(), maxRounds: Number(form.maxRounds),
        mustVisit: form.mustVisit.split(/[，,]/).map((item) => item.trim()).filter(Boolean),
      })
      setActionMessage(`${response.reason}；${response.suggestion}`)
      if (!response.accepted) return
      setState({ kind: 'loading', request, sessionId: state.sessionId })
      await watchSession(state.sessionId, request, currentRequestId)
    } catch (reason) {
      setActionMessage(reason instanceof Error ? reason.message : '续修请求失败')
    }
  }

  async function acceptCurrent() {
    if (state.kind !== 'done' || !state.sessionId || state.result.status !== 'AWAITING_USER') return
    const currentRequestId = ++requestId.current
    try {
      const response = await resumePlanning(state.sessionId, 'SATISFIED')
      setActionMessage(`${response.reason}；${response.suggestion}`)
      if (!response.accepted) return
      setState({ kind: 'loading', request: state.request, sessionId: state.sessionId })
      await watchSession(state.sessionId, state.request, currentRequestId)
    } catch (reason) {
      setActionMessage(reason instanceof Error ? reason.message : '确认方案失败')
    }
  }

  async function rollbackCurrent(version: number) {
    if (state.kind !== 'done' || !state.sessionId) return
    try {
      const response = await rollbackPlanning(state.sessionId, version)
      setActionMessage(`${response.reason}；${response.suggestion}`)
      if (!response.accepted) return
      const snapshot = await getPlanningSession(state.sessionId)
      if (snapshot.result) setState({ ...state, markdown: snapshot.result.answer, model: snapshot.result.model,
        elapsedMs: snapshot.result.elapsedMs, result: snapshot.result,
        versions: snapshot.versions, activeVersion: snapshot.activeVersion })
      setTimeline(snapshot.events.filter((event) => event.type !== 'HEARTBEAT'))
    } catch (reason) {
      setActionMessage(reason instanceof Error ? reason.message : '回滚失败')
    }
  }

  async function answerPreference(candidateId: string, remember: boolean) {
    const sessionId = state.kind === 'done' || state.kind === 'loading' ? state.sessionId : undefined
    if (!sessionId) return
    try {
      const response = await confirmPreference(sessionId, candidateId, remember)
      setActionMessage(response.message)
      const snapshot = await getPlanningSession(sessionId)
      setTimeline(snapshot.events.filter((event) => event.type !== 'HEARTBEAT'))
    } catch (reason) {
      setActionMessage(reason instanceof Error ? reason.message : '偏好确认失败')
    }
  }

  async function sendChat(confirmed = false) {
    const sessionId = state.kind === 'done' || state.kind === 'loading' ? state.sessionId : undefined
    if (!sessionId || chatSending || (!confirmed && !chatInput.trim())) return
    setChatSending(true)
    setChatError('')
    try {
      const response = await chatPlanning(sessionId, confirmed ? '' : chatInput.trim(), confirmed)
      setChatResponse(response)
      setActionMessage(response.text)
      if (!confirmed) setChatInput('')
      const snapshot = await getPlanningSession(sessionId)
      setConversationHistory(snapshot.conversationHistory ?? [])
      if (response.decision !== 'DIRECT_EXECUTION') return
      applyIntentToForm(response)
      const request = state.kind === 'done' || state.kind === 'loading' ? state.request : buildRequest(form)
      if (snapshot.state === 'RUNNING' || snapshot.state === 'REVISING') {
        const currentRequestId = ++requestId.current
        setState({ kind: 'loading', request, sessionId,
          cancelling: response.intent.action === 'CANCEL' })
        await watchSession(sessionId, request, currentRequestId)
      } else if (snapshot.result) {
        setState({ kind: 'done', markdown: snapshot.result.answer, model: snapshot.result.model,
          elapsedMs: snapshot.result.elapsedMs, request, result: snapshot.result, sessionId,
          versions: snapshot.versions, activeVersion: snapshot.activeVersion })
        setTimeline(snapshot.events.filter((event) => event.type !== 'HEARTBEAT'))
      }
    } catch (reason) {
      const message = reason instanceof Error ? reason.message : '自然语言操作失败'
      setChatError(message)
      setActionMessage(message)
    } finally {
      setChatSending(false)
    }
  }

  function applyIntentToForm(response: PlanningChatResponse) {
    const slots = response.intent.slots
    setForm((current) => {
      if (response.intent.action === 'REVISE_BUDGET' && slots.budget !== null)
        return { ...current, budget: String(slots.budget) }
      if (response.intent.action === 'REVISE_HOTEL_PRICE' && slots.maxHotelPrice !== null)
        return { ...current, maxNightlyPrice: String(slots.maxHotelPrice) }
      if (response.intent.action === 'ADD_MUST_VISIT' && slots.mustVisit.length > 0) {
        const existing = current.mustVisit.split(/[，,]/).map((item) => item.trim()).filter(Boolean)
        const combined = [...new Set([...existing, ...slots.mustVisit])]
        return { ...current, mustVisit: combined.join('，') }
      }
      if (response.intent.action === 'ADJUST_PACE' && slots.pacePreference)
        return { ...current, preferences: slots.pacePreference }
      return current
    })
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const days = Number(form.days)
    const budget = Number(form.budget)
    const maxNightlyPrice = Number(form.maxNightlyPrice)
    const maxRounds = Number(form.maxRounds)
    if (!form.origin.trim()) return setValidation('请输入出发地')
    if (!form.destination.trim()) return setValidation('请输入目的地')
    if (!form.departureDate) return setValidation('请选择出发日期')
    if (!Number.isInteger(days) || days < 1 || days > 7) return setValidation('天数请输入 1 到 7 的整数')
    if (!Number.isFinite(budget) || budget <= 0) return setValidation('预算请输入大于 0 的金额')
    if (!Number.isFinite(maxNightlyPrice) || maxNightlyPrice < 0) return setValidation('酒店每晚限价请输入大于等于 0 的金额')
    if (!Number.isInteger(maxRounds) || maxRounds < 1 || maxRounds > 5) return setValidation('最大轮次请输入 1 到 5 的整数')

    setValidation('')
    const request = buildRequest(form)
    const currentRequestId = ++requestId.current
    eventSource.current?.close()
    setTimeline([])
    setConversationHistory([])
    setCancelAccepted(false)
    setState({ kind: 'loading', request })
    try {
      const { sessionId } = await startPlanning({ origin: form.origin.trim(), destination: form.destination.trim(), startDate: form.departureDate, days, budget, preferences: form.preferences.trim(), maxNightlyPrice, maxRounds, mustVisit: form.mustVisit.split(/[，,]/).map((item) => item.trim()).filter(Boolean) }, simulateFailure)
      if (currentRequestId !== requestId.current) return
      setState({ kind: 'loading', request, sessionId })
      await watchSession(sessionId, request, currentRequestId)
    } catch (reason) {
      if (currentRequestId !== requestId.current) return
      setState({ kind: 'error', message: reason instanceof Error ? reason.message : '未知错误' })
    }
  }

  const fieldClass = 'mt-2 w-full rounded-xl border border-slate-200 bg-white px-3 py-2.5 text-sm outline-none transition focus:border-teal-500 focus:ring-2 focus:ring-teal-100'

  return <div className="min-h-screen bg-slate-100 text-slate-900">
    <header className="flex items-center justify-between border-b border-slate-200 bg-white px-6 py-4 shadow-sm">
      <div><h1 className="text-xl font-bold tracking-tight">LoopTrip</h1><p className="text-xs text-slate-500">旅行规划工作台</p></div>
      <div className="flex items-center gap-2">
        <button type="button" onClick={() => setEventStreamOpen(true)}
          className="rounded-full border border-slate-200 bg-white px-3 py-1.5 text-sm font-medium text-slate-700 transition hover:border-teal-300 hover:bg-teal-50 hover:text-teal-800"
          aria-haspopup="dialog" aria-expanded={eventStreamOpen}>
          SSE 事件流{timeline.length > 0 ? ` · ${timeline.length}` : ''}
        </button>
        <span className="rounded-full bg-teal-50 px-3 py-1.5 text-sm font-medium text-teal-800">{metaError ? '元信息加载失败' : `Ch${meta.chapter} · ${meta.model}`}</span>
      </div>
    </header>
    {eventStreamOpen && <div className="fixed inset-0 z-50 bg-slate-950/20" role="presentation"
      onMouseDown={(event) => { if (event.target === event.currentTarget) setEventStreamOpen(false) }}>
      <section role="dialog" aria-modal="true" aria-labelledby="event-stream-title"
        className="absolute right-4 top-20 flex max-h-[min(72vh,720px)] w-[min(92vw,520px)] flex-col overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-2xl sm:right-6">
        <header className="flex items-start justify-between gap-4 border-b border-slate-100 px-5 py-4">
          <div>
            <p className="text-xs font-semibold uppercase tracking-widest text-teal-700">实时通道</p>
            <h2 id="event-stream-title" className="mt-1 text-base font-semibold">SSE 完整事件流</h2>
            <p className="mt-1 text-xs text-slate-500">显示公网白名单过滤后的事件内容，共 {timeline.length} 条。</p>
          </div>
          <button type="button" onClick={() => setEventStreamOpen(false)} aria-label="关闭事件流"
            className="rounded-lg border border-slate-200 px-2.5 py-1.5 text-sm text-slate-500 hover:bg-slate-50">关闭</button>
        </header>
        <div className="min-h-0 flex-1 overflow-y-auto p-4">
          {timeline.length === 0
            ? <div className="rounded-xl border border-dashed border-slate-200 bg-slate-50 p-5 text-center text-sm text-slate-500">当前还没有规划事件。提交请求后，事件会按接收顺序显示在这里。</div>
            : <ol className="space-y-3">{timeline.map((event, index) => <li key={`stream-${event.round}-${event.type}-${index}`}
              className="overflow-hidden rounded-xl border border-slate-200 bg-slate-950">
              <div className="flex items-center justify-between gap-3 border-b border-white/10 px-3 py-2 text-xs">
                <span className="font-semibold text-teal-300">{String(index + 1).padStart(2, '0')} · {event.type}</span>
                <span className="text-slate-400">{event.round > 0 ? `第 ${event.round} 轮` : '会话级'}</span>
              </div>
              <pre className="overflow-x-auto whitespace-pre-wrap break-words p-3 text-[11px] leading-5 text-slate-200">{JSON.stringify(event, null, 2)}</pre>
            </li>)}</ol>}
        </div>
      </section>
    </div>}
    <main className="mx-auto grid max-w-[1600px] items-start gap-5 p-5 lg:grid-cols-[320px_minmax(0,1fr)_260px]">
      <section className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm" aria-labelledby="request-title">
        <p className="text-xs font-semibold uppercase tracking-widest text-teal-700">01 / 输入</p>
        <h2 id="request-title" className="mt-1 text-lg font-semibold">旅行请求</h2>
        <p className="mb-5 mt-1 text-sm text-slate-500">填写想法，生成一份行程草案。</p>
        <form onSubmit={submit} className="space-y-4" noValidate>
          <div className="grid grid-cols-2 gap-3">
            <label className="block text-sm font-medium">出发地<input className={fieldClass} value={form.origin} onChange={(event) => setForm({ ...form, origin: event.target.value })} placeholder="例如：北京" /></label>
            <label className="block text-sm font-medium">目的地<input className={fieldClass} value={form.destination} onChange={(event) => setForm({ ...form, destination: event.target.value })} placeholder="例如：杭州" /></label>
          </div>
          <label className="block text-sm font-medium">出发日期<input className={fieldClass} type="date" value={form.departureDate} onChange={(event) => setForm({ ...form, departureDate: event.target.value })} /></label>
          <div className="grid grid-cols-2 gap-3">
            <label className="block text-sm font-medium">天数<input className={fieldClass} type="number" min="1" max="7" step="1" value={form.days} onChange={(event) => setForm({ ...form, days: event.target.value })} /></label>
            <label className="block text-sm font-medium">预算（元）<input className={fieldClass} type="number" min="0" step="1" value={form.budget} onChange={(event) => setForm({ ...form, budget: event.target.value })} placeholder="例如：3000" /></label>
          </div>
          <label className="block text-sm font-medium">酒店每晚限价（元）<input className={fieldClass} type="number" min="0" step="1" value={form.maxNightlyPrice} onChange={(event) => setForm({ ...form, maxNightlyPrice: event.target.value })} placeholder="0 表示不限价" /></label>
          <label className="block text-sm font-medium">最大轮次<input className={fieldClass} type="number" min="1" max="5" step="1" value={form.maxRounds} onChange={(event) => setForm({ ...form, maxRounds: event.target.value })} /></label>
          <label className="block text-sm font-medium">偏好<textarea className={`${fieldClass} min-h-28 resize-y`} value={form.preferences} onChange={(event) => setForm({ ...form, preferences: event.target.value })} placeholder="例如：喜欢慢节奏、自然风景和当地美食" /></label>
          <label className="block text-sm font-medium">必去景点<textarea className={`${fieldClass} min-h-20 resize-y`} value={form.mustVisit} onChange={(event) => setForm({ ...form, mustVisit: event.target.value })} placeholder="多个景点用逗号分隔，例如：灵隐寺，西湖" /></label>
          {validation && <p role="alert" className="rounded-lg bg-rose-50 px-3 py-2 text-sm text-rose-700">{validation}</p>}
          <button type="submit" disabled={state.kind === 'loading'} className="w-full rounded-xl bg-teal-700 px-4 py-3 text-sm font-semibold text-white transition hover:bg-teal-800 disabled:opacity-60">{state.kind === 'loading' ? '规划中…' : '生成行程'}</button>
        </form>
        {state.kind === 'loading' && state.sessionId && <button type="button" onClick={() => void cancelCurrent()} disabled={state.cancelling} className="mt-3 w-full rounded-xl border border-amber-300 bg-amber-50 px-4 py-2.5 text-sm font-semibold text-amber-800 disabled:opacity-60">{state.cancelling ? '正在收尾当前一轮…' : '取消规划'}</button>}
        {state.kind === 'done' && state.sessionId && <button type="button" onClick={() => void reviseCurrent()} className="mt-3 w-full rounded-xl border border-blue-300 bg-blue-50 px-4 py-2.5 text-sm font-semibold text-blue-800">按当前输入续修</button>}
        {state.kind === 'done' && state.sessionId && state.result.status === 'AWAITING_USER' && <button type="button" onClick={() => void acceptCurrent()} className="mt-2 w-full rounded-xl bg-emerald-700 px-4 py-2.5 text-sm font-semibold text-white">满意，结束规划</button>}
        {actionMessage && <p className="mt-3 rounded-lg bg-slate-50 px-3 py-2 text-xs leading-5 text-slate-600">{actionMessage}</p>}
        {(state.kind === 'done' || state.kind === 'loading') && state.sessionId && <section className="mt-4 border-t border-slate-100 pt-4" aria-labelledby="natural-language-title">
          <h3 id="natural-language-title" className="text-sm font-semibold text-slate-800">用一句话调整</h3>
          <p className="mt-1 text-xs leading-5 text-slate-500">例如：太贵了、第二天太赶、还是上一版好、雷峰塔几点关门。</p>
          {conversationHistory.length > 0 && <ol className="mt-3 max-h-72 space-y-3 overflow-y-auto rounded-xl bg-slate-50 p-3" aria-label="历史对话">
            {conversationHistory.map((turn, index) => <li key={`${turn.createdAt}-${index}`} className="space-y-2">
              <div className="ml-6 rounded-xl rounded-br-sm bg-teal-700 px-3 py-2 text-xs leading-5 text-white">
                <p className="mb-1 text-[10px] font-semibold uppercase tracking-wide text-teal-100">你</p>
                <p>{turn.userText}</p>
              </div>
              <div className="mr-6 rounded-xl rounded-bl-sm border border-slate-200 bg-white px-3 py-2 text-xs leading-5 text-slate-700">
                <div className="mb-1 flex flex-wrap gap-1.5">
                  <span className="font-semibold text-slate-900">系统</span>
                  <span className="rounded-full bg-blue-50 px-1.5 text-[10px] text-blue-700">{turn.action}</span>
                  <span className="rounded-full bg-slate-100 px-1.5 text-[10px] text-slate-500">{turn.decision}</span>
                </div>
                <p>{turn.assistantText}</p>
              </div>
            </li>)}
          </ol>}
          <div className="mt-2 flex gap-2">
            <input value={chatInput} onChange={(event) => setChatInput(event.target.value)}
              disabled={chatSending}
              onKeyDown={(event) => { if (event.key === 'Enter') { event.preventDefault(); void sendChat(false) } }}
              className={fieldClass} placeholder="说说你想怎么改" />
            <button type="button" disabled={chatSending || !chatInput.trim()} onClick={() => void sendChat(false)}
              className="shrink-0 rounded-xl bg-slate-800 px-4 py-2 text-sm font-semibold text-white disabled:opacity-50">
              {chatSending ? '识别中…' : '发送'}
            </button>
          </div>
          {chatSending && <p role="status" className="mt-3 rounded-lg bg-blue-50 px-3 py-2 text-xs text-blue-700">正在理解你的意思…</p>}
          {chatError && <p role="alert" className="mt-3 rounded-lg bg-rose-50 px-3 py-2 text-xs text-rose-700">{chatError}</p>}
          {chatResponse && !chatSending && <div className="mt-3 rounded-xl border border-blue-200 bg-blue-50 p-3 text-xs leading-5 text-blue-900" aria-live="polite">
            <div className="flex flex-wrap gap-2">
              <span className="rounded-full bg-white px-2 py-0.5 font-semibold">{chatResponse.intent.action}</span>
              <span className="rounded-full bg-white px-2 py-0.5">{chatResponse.decision}</span>
            </div>
            {chatResponse.intent.echo && <p className="mt-2">理解：{chatResponse.intent.echo}</p>}
            <p className="mt-1 font-medium">{chatResponse.text}</p>
          </div>}
          {chatResponse?.decision === 'AWAITING_CONFIRMATION' && <div className="mt-3 flex gap-2">
            <button type="button" disabled={chatSending} onClick={() => void sendChat(true)}
              className="rounded-lg bg-blue-700 px-3 py-2 text-xs font-semibold text-white">确认执行</button>
            <button type="button" onClick={() => setChatResponse(null)}
              className="rounded-lg border border-slate-200 px-3 py-2 text-xs text-slate-600">不执行</button>
          </div>}
          {chatResponse?.decision === 'SUGGEST_NEW_SESSION' && chatResponse.intent.slots.destination && <button
            type="button" onClick={() => {
              setForm({ ...form, destination: chatResponse.intent.slots.destination ?? form.destination })
              preview('idle')
              setChatResponse(null)
            }} className="mt-3 rounded-lg border border-teal-300 bg-teal-50 px-3 py-2 text-xs font-semibold text-teal-800">
            使用“{chatResponse.intent.slots.destination}”开启新行程
          </button>}
        </section>}
        {USE_MOCK && <label className="mt-5 flex items-center gap-2 border-t border-slate-100 pt-5 text-xs text-slate-500"><input type="checkbox" checked={simulateFailure} onChange={(event) => setSimulateFailure(event.target.checked)} className="accent-teal-700" />下次提交模拟失败</label>}
      </section>
      <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-sm" aria-labelledby="itinerary-title">
        <div className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-100 px-6 py-5">
          <div><p className="text-xs font-semibold uppercase tracking-widest text-teal-700">02 / 结果</p><h2 id="itinerary-title" className="mt-1 text-lg font-semibold">行程草案</h2></div>
          {state.kind === 'done' && <span className="rounded-full bg-slate-100 px-3 py-1.5 text-xs font-medium text-slate-600">{state.model} · {(state.elapsedMs / 1000).toFixed(1)} 秒</span>}
        </div>
        <div className="flex flex-wrap items-center gap-2 border-b border-slate-100 px-6 py-3"><span className="mr-1 text-xs text-slate-500">状态预览</span>{(['idle', 'loading', 'done', 'error'] as const).map((kind) => <button key={kind} type="button" onClick={() => preview(kind)} aria-pressed={state.kind === kind} className={`rounded-full px-3 py-1 text-xs font-medium transition ${state.kind === kind ? 'bg-teal-700 text-white' : 'bg-slate-100 text-slate-600 hover:bg-slate-200'}`}>{kind}</button>)}</div>
        <div className="border-b border-slate-100 px-6 py-5">
          {runtimeGraph
            ? <RuntimeGraph graph={runtimeGraph} events={timeline}
                active={state.kind === 'loading' || (state.kind === 'done' && state.result.status === 'AWAITING_USER')}
                cancelAccepted={cancelAccepted} />
            : <div className="rounded-xl border border-dashed border-slate-200 bg-slate-50 px-4 py-5 text-sm text-slate-500">
                {graphError || '正在加载运行时图…'}
              </div>}
        </div>
        <div className="p-6" aria-live="polite">
          {state.kind === 'done' && state.sessionId && <section className="mb-6 rounded-xl border border-slate-200 bg-slate-50 p-4" aria-label="版本与续修">
            <div>
              <div>
                <h3 className="text-sm font-semibold text-slate-800">版本链</h3>
                {(state.versions?.length ?? 0) > 0
                  ? <div className="mt-2 flex flex-wrap gap-2">{state.versions?.map((version) => <button type="button" key={version.version} disabled={version.version === state.activeVersion} onClick={() => void rollbackCurrent(version.version)} className="rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 text-xs disabled:bg-teal-50 disabled:text-teal-700">v{version.version} · {version.terminalState}</button>)}</div>
                  : <p className="mt-1 text-xs text-slate-500">暂无可回滚版本</p>}
              </div>
            </div>
          </section>}
          {state.kind === 'idle' && <div className="flex flex-col items-center justify-center py-12 text-center"><div className="mb-5 flex h-16 w-16 items-center justify-center rounded-2xl bg-teal-50 text-3xl text-teal-700">✦</div><h3 className="text-xl font-semibold">从一次旅行想法开始</h3><p className="mt-2 max-w-sm text-sm leading-6 text-slate-500">在左侧填写目的地、天数和预算，然后生成行程草案。</p></div>}
          {state.kind === 'loading' && <div role="status"><div className="mb-6 flex items-center justify-between"><div><h3 className="font-semibold">正在整理行程</h3><p className="mt-1 text-sm text-slate-500">实时过程已显示在右侧</p></div><span className="h-3 w-3 animate-pulse rounded-full bg-teal-500" /></div><div className="animate-pulse space-y-5"><div className="h-8 w-2/3 rounded-lg bg-slate-200" /><div className="h-4 w-full rounded bg-slate-100" /><div className="h-4 w-5/6 rounded bg-slate-100" /><div className="mt-8 h-6 w-1/3 rounded bg-slate-200" /><div className="h-4 w-full rounded bg-slate-100" /></div></div>}
          {state.kind === 'done' && <div><div className={`mb-4 rounded-xl px-4 py-3 text-sm font-semibold ${state.result.terminalState === 'SUCCESS' ? 'bg-emerald-50 text-emerald-800' : state.result.status === 'AWAITING_USER' ? 'bg-blue-50 text-blue-800' : 'bg-amber-50 text-amber-900'}`}>{state.result.terminalState ?? 'AWAITING_USER'} · {state.result.reason}</div>{state.result.stopReport && <div className="mb-4 rounded-xl bg-amber-50 px-4 py-3 text-sm text-amber-900"><strong>{state.result.stopReport.guardCode}</strong><p>{state.result.stopReport.evidence}</p><p>建议：{state.result.stopReport.suggestion}</p></div>}{state.result.problems.length > 0 && <ul className="mb-4 list-disc rounded-xl bg-amber-50 px-8 py-3 text-sm text-amber-900">{state.result.problems.map((problem) => <li key={problem}>{problem}</li>)}</ul>}<p className="mb-6 rounded-xl bg-slate-50 px-4 py-3 text-xs leading-5 text-slate-500">请求：{state.request}</p><ReactMarkdown components={{ h1: ({ children }) => <h3 className="mb-3 text-2xl font-bold">{children}</h3>, h2: ({ children }) => <h4 className="mb-3 mt-8 border-l-4 border-teal-600 pl-3 text-lg font-semibold">{children}</h4>, p: ({ children }) => <p className="my-3 text-sm leading-7 text-slate-700">{children}</p>, ul: ({ children }) => <ul className="my-3 list-disc space-y-2 pl-6 text-sm leading-7 text-slate-700">{children}</ul>, blockquote: ({ children }) => <blockquote className="mt-8 rounded-xl bg-amber-50 px-4 py-2 text-sm text-amber-900">{children}</blockquote> }}>{state.markdown}</ReactMarkdown></div>}
          {state.kind === 'error' && <div role="alert" className="flex flex-col items-center justify-center py-12 text-center"><div className="mb-5 flex h-16 w-16 items-center justify-center rounded-2xl bg-rose-50 text-3xl text-rose-600">!</div><h3 className="text-xl font-semibold">行程生成失败</h3><p className="mt-2 max-w-sm text-sm leading-6 text-slate-600">{state.message}</p><p className="mt-2 text-xs text-slate-400">可以修改请求后重新提交。</p></div>}
        </div>
      </section>
      <aside className="flex flex-col rounded-2xl border border-slate-200 bg-white p-5 shadow-sm" aria-labelledby="process-title">
        <p className="text-xs font-semibold uppercase tracking-widest text-teal-700">03 / 过程</p>
        <h2 id="process-title" className="mt-1 text-lg font-semibold">执行过程</h2>
        <div className="mt-5 space-y-5">
          {timeline.filter((event) => event.type === 'PREFERENCE_LEARNED' && event.preferenceId
            && !timeline.some((later) => later.preferenceId === event.preferenceId
              && (later.type === 'PREFERENCE_CONFIRMED' || later.type === 'PREFERENCE_FORGOTTEN')))
            .map((event) => <section key={event.preferenceId} className="rounded-xl border border-violet-200 bg-violet-50 p-4" aria-label="偏好确认">
              <p className="text-xs font-semibold text-violet-800">发现可学习的偏好</p>
              <p className="mt-2 text-sm font-medium text-slate-800">{event.preferenceContent}</p>
              {event.preferenceCondition && <p className="mt-1 text-xs text-violet-700">适用条件：{event.preferenceCondition}</p>}
              <div className="mt-3 flex gap-2">
                <button type="button" onClick={() => void answerPreference(event.preferenceId!, true)}
                  className="rounded-lg bg-violet-700 px-3 py-1.5 text-xs font-semibold text-white">记住</button>
                <button type="button" onClick={() => void answerPreference(event.preferenceId!, false)}
                  className="rounded-lg border border-violet-200 bg-white px-3 py-1.5 text-xs text-violet-700">不保存</button>
              </div>
            </section>)}
          {timeline.length === 0 ? <div className="rounded-xl border border-dashed border-slate-200 bg-slate-50 p-5 text-sm leading-6 text-slate-500">提交后将在这里实时显示预检、生成、工具、检查、反馈和最终状态。</div> :
            <ol className="space-y-3 border-l-2 border-teal-100 pl-4">{timeline.map((event, index) => <li key={`${event.round}-${event.type}-${index}`} className="text-xs leading-5 text-slate-600"><div className="flex items-center justify-between gap-2"><span className="font-semibold text-slate-800">{event.type}</span><span className="text-slate-400">{event.round > 0 ? `第 ${event.round} 轮` : '准备阶段'}</span></div><p>{event.message}</p>{event.action && <p className="text-blue-700">动作：{event.action}</p>}{event.problemsCount !== null && <p className="text-rose-600">问题数：{event.problemsCount}</p>}{event.model && <p>模型：{event.model}{event.elapsedMs !== null ? ` · ${event.elapsedMs}ms` : ''}</p>}</li>)}</ol>}
          {state.kind === 'done' && <div className="space-y-5 border-t border-slate-100 pt-5">
            {state.result.roundSnapshots.map((snapshot) => <section key={snapshot.round} aria-labelledby={`round-${snapshot.round}-title`}>
              <h3 id={`round-${snapshot.round}-title`} className="mb-2 text-sm font-semibold">第 {snapshot.round} 轮</h3>
              <p className="mb-2 text-xs text-slate-500">估算 Token {snapshot.estimatedTokens} · 墙钟耗时 {snapshot.roundElapsedMs}ms</p>
              {snapshot.problems.length === 0 ? <p className="mb-3 rounded-lg bg-emerald-50 px-3 py-2 text-xs font-medium text-emerald-700">本轮验收通过</p> : <ul className="mb-3 list-disc space-y-1 rounded-lg bg-rose-50 px-7 py-2 text-xs text-rose-700">{snapshot.problems.map((problem, index) => <li key={`problem-${index}`}>{problem}</li>)}</ul>}
              <div className="space-y-3">
                {(['C1', 'C2', 'C3', 'C4', 'C5', 'C6', 'C7'] as const).map((code) => {
                  const check = snapshot.constraintResults.find((item) => item.code === code)
                  if (!check) return <div key={code} role="alert" className="rounded-xl border border-rose-300 bg-rose-50 p-3"><p className="text-xs font-semibold text-rose-700">{code} · 检查结果缺失</p></div>
                  return <div key={check.code} className={`rounded-xl border p-3 ${check.passed ? 'border-emerald-200 bg-emerald-50' : check.severity === 'SOFT' ? 'border-amber-200 bg-amber-50' : 'border-rose-200 bg-rose-50'}`}><p className="text-xs font-semibold">{check.code} · {check.name} · {check.severity}</p><p className={`mt-1 text-sm font-bold ${check.passed ? 'text-emerald-700' : check.severity === 'SOFT' ? 'text-amber-700' : 'text-rose-700'}`}>{check.passed ? '✓ 通过' : '✕ 未通过'}</p><ul className="mt-2 list-disc space-y-1 pl-4 text-xs text-slate-600">{check.evidence.map((item, index) => <li key={`${check.code}-evidence-${index}`}>{item}</li>)}</ul>{check.suggestions.length > 0 && <p className="mt-2 text-xs text-rose-700">建议：{check.suggestions.join('；')}</p>}</div>
                })}
              </div>
              {snapshot.feedback.length > 0 && <div className="mt-3 rounded-lg bg-blue-50 px-3 py-2 text-xs text-blue-700"><strong>进入下一轮的反馈：</strong>{snapshot.feedback.join('；')}</div>}
              <ol className="mt-3 space-y-2 border-l-2 border-slate-200 pl-3">{snapshot.events.map((event, index) => <li key={`${event.type}-${index}`} className="text-xs leading-5 text-slate-600"><span className="font-medium text-slate-800">{event.type}</span><br />{event.message}</li>)}</ol>
            </section>)}
          </div>}
        </div>
      </aside>
    </main>
  </div>
}

createRoot(document.getElementById('root')!).render(<App />)
