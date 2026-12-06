export const USE_MOCK = false
export const COURSE_USER_ID = 'course-demo-user'

export type PlanRequest = {
  origin: string
  destination: string
  startDate: string
  days: number
  budget: number
  preferences: string
  maxNightlyPrice: number
  maxRounds: number
  mustVisit: string[]
}

export type PlanningEvent = {
  round: number
  type: 'PREFLIGHT_PASSED' | 'ROUND_STARTED' | 'CONTEXT_ASSEMBLED' | 'TOOL_CALLED' | 'GENERATION_COMPLETED' | 'REVIEW_COMPLETED' | 'FEEDBACK_PREPARED' | 'PLANNING_FINISHED' | 'GUARD_TRIGGERED' | 'CANCEL_REQUESTED' | 'REVISION_ACCEPTED' | 'ROLLBACK_APPLIED' | 'REVISION_STARTED' | 'ROLLBACK_COMPLETED' | 'INTENT_RECOGNIZED' | 'PREFERENCE_LEARNED' | 'PREFERENCE_CONFIRMED' | 'PREFERENCE_FORGOTTEN' | 'AWAITING_USER' | 'USER_RESUMED' | 'CANCELLED' | 'HEARTBEAT'
  message: string
}

export type PlanningStreamEvent = PlanningEvent & {
  elapsedMs: number | null
  model: string | null
  passed: boolean | null
  problemsCount: number | null
  action?: PlanningIntentAction | null
  slots?: PlanningIntentSlots | null
  echo?: string | null
  preferenceId?: string | null
  preferenceField?: string | null
  preferenceContent?: string | null
  preferenceCondition?: string | null
  preferenceState?: string | null
  confidence?: number | null
  nodeId?: string | null
  phase?: string | null
  outcome?: string | null
  reason?: string | null
  resultCount?: number | null
}

export type RuntimeGraphDefinition = {
  startNode: string
  terminalNodes: string[]
  nodes: { id: string }[]
  edges: { from: string; to: string }[]
  joins: { sources: string[]; target: string; nodeTimeoutMs: number; groupTimeoutMs: number }[]
  interruptNode: string | null
  maxSteps: number
}

export type PlanningIntentAction = 'REVISE_BUDGET' | 'REVISE_HOTEL_PRICE' | 'ADD_MUST_VISIT'
  | 'ADJUST_PACE' | 'CANCEL' | 'ROLLBACK' | 'NEW_SESSION' | 'ASK_QUESTION' | 'UNKNOWN'
export type PlanningIntentSlots = {
  budget: number | null
  maxHotelPrice: number | null
  mustVisit: string[]
  pacePreference: string | null
  destination: string | null
  question: string | null
  version: number | null
}
export type PlanningChatResponse = {
  sessionId: string
  intent: { action: PlanningIntentAction; slots: PlanningIntentSlots; echo: string }
  decision: 'DIRECT_EXECUTION' | 'AWAITING_CONFIRMATION' | 'CLARIFICATION' | 'SUGGEST_NEW_SESSION'
  text: string
  operationResult: unknown
}

export type RoundSnapshot = {
  round: number
  tripPlan: TripPlan | null
  renderedMarkdown: string
  problems: string[]
  constraintResults: ConstraintCheckResult[]
  feedback: string[]
  events: PlanningEvent[]
  estimatedTokens: number
  roundElapsedMs: number
}

export type ConstraintCheckResult = {
  code: string
  name: string
  severity: 'HARD' | 'SOFT'
  passed: boolean
  evidence: string[]
  suggestions: string[]
}

export type PlanResult = {
  tripPlan: TripPlan | null
  answer: string
  model: string
  elapsedMs: number
  status: 'AWAITING_USER' | 'COMPLETED' | 'MAX_ROUNDS'
  reason: string
  roundsUsed: number
  problems: string[]
  constraintChecks: ConstraintCheckResult[]
  roundSnapshots: RoundSnapshot[]
  events: PlanningEvent[]
  terminalState: 'SUCCESS' | 'GUARDED' | 'INFEASIBLE' | 'UNSUPPORTED' | 'CANCELLED' | null
  stopReport: { guardCode: string; reason: string; evidence: string; suggestion: string } | null
}

export type TripPlan = {
  origin: string
  destination: string
  startDate: string
  days: number
  flights: unknown
  dailyPlans: unknown[]
}

export type PlanningSessionSnapshot = {
  sessionId: string
  state: 'CREATED' | 'RUNNING' | 'REVISING' | 'AWAITING_USER' | 'CLOSED'
  terminalState: PlanResult['terminalState'] | null
  events: PlanningStreamEvent[]
  result: PlanResult | null
  error: { errorCode: string; message: string } | null
  activeVersion: number | null
  versions: VersionSummary[]
  conversationHistory: PlanningConversationTurn[]
}

export type PlanningConversationTurn = {
  userText: string
  confirmed: boolean
  action: PlanningIntentAction
  decision: PlanningChatResponse['decision']
  echo: string
  assistantText: string
  createdAt: string
}

export type VersionSummary = { version: number; terminalState: Exclude<PlanResult['terminalState'], null>; rounds: number; estimatedTokens: number; problemsCount: number; answer: string }
export type RevisionRequest = { origin?: string; destination?: string; startDate?: string; days?: number; budget?: number; maxHotelPrice?: number; preferences?: string; maxRounds?: number; mustVisit?: string[] }

export const MOCK_ITINERARY = `# 杭州三日轻旅行

## 第 1 天
- 游览西湖景区
- 入住湖滨酒店

## 第 2 天
- 参观中国丝绸博物馆

## 第 3 天
- 游览灵隐飞来峰景区

预计总花费 3000 元`

export async function startPlanning(request: PlanRequest, simulateFailure = false): Promise<{ sessionId: string }> {
  if (USE_MOCK) {
    await new Promise((resolve) => window.setTimeout(resolve, 1500))
    if (simulateFailure) throw new Error('模拟行程生成失败，请重试')
    return { sessionId: 'mock' }
  }
  const response = await fetch('/api/plan/ask', {
    method: 'POST', headers: { 'Content-Type': 'application/json', 'X-User-Id': COURSE_USER_ID }, body: JSON.stringify(request),
  })
  const payload: unknown = await response.json()
  if (!response.ok) {
    const message = isRecord(payload) && typeof payload.message === 'string' ? payload.message : `请求失败（HTTP ${response.status}）`
    throw new Error(message)
  }
  if (!isRecord(payload) || typeof payload.sessionId !== 'string') throw new Error('服务端返回格式错误')
  return { sessionId: payload.sessionId }
}

export async function getRuntimeGraph(signal?: AbortSignal): Promise<RuntimeGraphDefinition> {
  const response = await fetch('/api/graph', { signal })
  const payload: unknown = await response.json()
  if (!response.ok || !isRecord(payload) || !Array.isArray(payload.nodes) || !Array.isArray(payload.edges))
    throw new Error('运行时图加载失败')
  return payload as RuntimeGraphDefinition
}

export async function getPlanningSession(sessionId: string): Promise<PlanningSessionSnapshot> {
  if (USE_MOCK) {
    const result: PlanResult = {
      tripPlan: null, answer: MOCK_ITINERARY, model: 'deepseek-flash', elapsedMs: 1500,
      status: 'COMPLETED', reason: '基础交付契约已通过', roundsUsed: 1, problems: [], constraintChecks: [], terminalState: 'SUCCESS', stopReport: null,
      roundSnapshots: [], events: [{ round: 1, type: 'PLANNING_FINISHED', message: '基础交付契约已通过' }],
    }
    return { sessionId, state: 'CLOSED', terminalState: 'SUCCESS', events: [], result, error: null, activeVersion: 1, versions: [], conversationHistory: [] }
  }
  const response = await fetch(`/api/plan/${encodeURIComponent(sessionId)}`)
  const payload: unknown = await response.json()
  if (!response.ok) {
    const message = isRecord(payload) && typeof payload.message === 'string' ? payload.message : `请求失败（HTTP ${response.status}）`
    throw new Error(message)
  }
  if (!isSessionSnapshot(payload)) throw new Error('会话快照格式错误')
  return payload
}

function isPlanResult(value: unknown): value is PlanResult {
  return isRecord(value) && typeof value.answer === 'string' && typeof value.model === 'string'
    && typeof value.elapsedMs === 'number' && (value.status === 'AWAITING_USER' || value.status === 'COMPLETED' || value.status === 'MAX_ROUNDS')
    && typeof value.reason === 'string' && typeof value.roundsUsed === 'number' && Array.isArray(value.problems) && Array.isArray(value.constraintChecks)
    && Array.isArray(value.roundSnapshots) && Array.isArray(value.events)
    && (value.terminalState === null || typeof value.terminalState === 'string')
}

function isSessionSnapshot(value: unknown): value is PlanningSessionSnapshot {
  return isRecord(value) && typeof value.sessionId === 'string'
    && (value.state === 'CREATED' || value.state === 'RUNNING' || value.state === 'REVISING' || value.state === 'AWAITING_USER' || value.state === 'CLOSED')
    && Array.isArray(value.events) && (value.result === null || isPlanResult(value.result))
    && (value.error === null || isRecord(value.error))
}

export async function cancelPlanning(sessionId: string): Promise<{ accepted: boolean; message: string }> {
  return postAction(`/api/plan/${encodeURIComponent(sessionId)}/cancel`)
}

export async function revisePlanning(sessionId: string, request: RevisionRequest): Promise<{ accepted: boolean; reason: string; suggestion: string }> {
  return postAction(`/api/plan/${encodeURIComponent(sessionId)}/revisions`, request)
}

export async function resumePlanning(sessionId: string, action: 'SATISFIED' | 'REVISE', revision?: RevisionRequest): Promise<{ accepted: boolean; awaitingUser: boolean; restartRequired: boolean; reason: string; suggestion: string }> {
  return postAction(`/api/plan/${encodeURIComponent(sessionId)}/resume`, { action, revision })
}

export async function rollbackPlanning(sessionId: string, version: number): Promise<{ accepted: boolean; reason: string; suggestion: string }> {
  return postAction(`/api/plan/${encodeURIComponent(sessionId)}/rollback?version=${version}`)
}

export async function chatPlanning(sessionId: string, utterance: string, confirmed = false): Promise<PlanningChatResponse> {
  return postAction(`/api/plan/${encodeURIComponent(sessionId)}/chat`, { utterance, confirmed })
}

export async function confirmPreference(sessionId: string, candidateId: string,
                                        remember: boolean): Promise<{ accepted: boolean; message: string }> {
  return postAction(`/api/plan/${encodeURIComponent(sessionId)}/preferences/${encodeURIComponent(candidateId)}/confirmation`, { remember })
}

async function postAction<T>(url: string, body?: unknown): Promise<T> {
  const headers: Record<string, string> = { 'X-User-Id': COURSE_USER_ID }
  if (body !== undefined) headers['Content-Type'] = 'application/json'
  const response = await fetch(url, { method: 'POST', headers, body: body === undefined ? undefined : JSON.stringify(body) })
  const payload: unknown = await response.json()
  if (!response.ok) {
    const message = isRecord(payload) && typeof payload.message === 'string' ? payload.message : `请求失败（HTTP ${response.status}）`
    throw new Error(message)
  }
  return payload as T
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null
}
