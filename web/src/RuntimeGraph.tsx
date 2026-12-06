import type { PlanningStreamEvent, RuntimeGraphDefinition } from './requestPlan'

export type RuntimeNodeStatus = 'idle' | 'running' | 'done' | 'degraded' | 'waiting'
type RuntimeNodeView = { status: RuntimeNodeStatus; reason?: string }

const POSITIONS: Record<string, { x: number; y: number }> = {
  preflight: { x: 20, y: 135 },
  flights: { x: 180, y: 20 },
  hotels: { x: 180, y: 95 },
  attractions: { x: 180, y: 170 },
  weather: { x: 180, y: 245 },
  generate: { x: 385, y: 135 },
  validate: { x: 545, y: 135 },
  awaitUser: { x: 705, y: 135 },
  __END__: { x: 855, y: 135 },
}

const COLORS: Record<RuntimeNodeStatus, { fill: string; stroke: string; text: string }> = {
  idle: { fill: '#f8fafc', stroke: '#cbd5e1', text: '#64748b' },
  running: { fill: '#dbeafe', stroke: '#2563eb', text: '#1d4ed8' },
  done: { fill: '#dcfce7', stroke: '#16a34a', text: '#15803d' },
  degraded: { fill: '#ffedd5', stroke: '#ea580c', text: '#c2410c' },
  waiting: { fill: '#ede9fe', stroke: '#7c3aed', text: '#6d28d9' },
}

export function deriveRuntimeNodeStates(graph: RuntimeGraphDefinition, events: PlanningStreamEvent[], active: boolean) {
  const states: Record<string, RuntimeNodeView> = Object.fromEntries(
    graph.nodes.map((node) => [node.id, { status: 'idle' as RuntimeNodeStatus }]))
  if (active && states[graph.startNode]) states[graph.startNode] = { status: 'running' }
  const factNodes = new Set(graph.joins.flatMap((join) => join.sources))
  let cancelled = false
  for (const event of events) {
    if (cancelled) break
    if (event.type === 'PREFLIGHT_PASSED') {
      states[graph.startNode] = { status: 'done' }
      factNodes.forEach((id) => { states[id] = { status: 'running' } })
    } else if (event.type === 'TOOL_CALLED' && event.nodeId && event.phase === 'COMPLETED') {
      states[event.nodeId] = event.outcome === 'DEGRADED'
        ? { status: 'degraded', reason: event.reason ?? event.message }
        : { status: 'done' }
    } else if (event.type === 'ROUND_STARTED') {
      states.generate = { status: 'running' }
      states.validate = { status: 'idle' }
    } else if (event.type === 'GENERATION_COMPLETED') {
      states.generate = { status: 'done' }
      states.validate = { status: 'running' }
    } else if (event.type === 'REVIEW_COMPLETED') {
      states.validate = { status: 'done' }
    } else if (event.type === 'AWAITING_USER') {
      states.awaitUser = { status: 'waiting' }
    } else if (event.type === 'USER_RESUMED') {
      states.awaitUser = { status: 'done' }
    } else if (event.type === 'GUARD_TRIGGERED') {
      for (const id of Object.keys(states)) {
        if (states[id].status === 'running') states[id] = { status: 'degraded', reason: event.message }
      }
    } else if (event.type === 'CANCELLED') {
      cancelled = true
      for (const id of Object.keys(states)) {
        if (states[id].status === 'running') states[id] = { status: 'degraded', reason: '任务已取消，节点未继续执行' }
      }
    }
  }
  return states
}

function point(id: string, index: number) {
  return POSITIONS[id] ?? { x: 30 + (index % 5) * 175, y: 25 + Math.floor(index / 5) * 100 }
}

function edgePath(from: { x: number; y: number }, to: { x: number; y: number }, terminal: boolean) {
  const x1 = from.x + 105
  const y1 = from.y + 22
  const x2 = to.x
  const y2 = to.y + 22
  if (terminal && x2 > x1 + 300) return `M ${x1} ${y1} C ${x1 + 70} 5, ${x2 - 70} 5, ${x2} ${y2}`
  if (x2 <= x1) return `M ${x1} ${y1} C ${x1 + 30} 325, ${x2 - 30} 325, ${x2} ${y2}`
  return `M ${x1} ${y1} C ${(x1 + x2) / 2} ${y1}, ${(x1 + x2) / 2} ${y2}, ${x2} ${y2}`
}

export default function RuntimeGraph({ graph, events, active, cancelAccepted }:
  { graph: RuntimeGraphDefinition; events: PlanningStreamEvent[]; active: boolean; cancelAccepted: boolean }) {
  const states = deriveRuntimeNodeStates(graph, events, active)
  const allIds = [...graph.nodes.map((node) => node.id), ...graph.terminalNodes.filter((id) => !graph.nodes.some((node) => node.id === id))]
  const positions = Object.fromEntries(allIds.map((id, index) => [id, point(id, index)]))
  const cancelled = events.some((event) => event.type === 'CANCELLED')
  const degraded = Object.entries(states).filter(([, value]) => value.status === 'degraded' && value.reason)

  return <section className="border-b border-slate-100 bg-slate-50/70 px-4 py-4" aria-labelledby="runtime-graph-title">
    <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
      <div><h3 id="runtime-graph-title" className="text-sm font-semibold text-slate-800">运行时执行图</h3>
        <p className="text-xs text-slate-500">拓扑来自后端当前 GraphDefinition</p></div>
      <span className="rounded-full bg-slate-900 px-3 py-1 text-xs font-semibold text-white">
        {graph.nodes.length} 个节点 · {graph.edges.length} 条边
      </span>
    </div>
    {(cancelAccepted || cancelled) && <div className={`mb-3 rounded-lg px-3 py-2 text-sm font-semibold ${cancelled ? 'bg-slate-800 text-white' : 'bg-amber-100 text-amber-900'}`}>
      {cancelled ? '取消终态：事件流已停止，当前最好版本已保留' : '取消已受理，正在收尾当前一轮'}
    </div>}
    <div className="overflow-x-auto rounded-xl border border-slate-200 bg-white">
      <svg viewBox="0 0 980 335" className="min-w-[780px] w-full" role="img" aria-label="旅行规划运行时图">
        <defs><marker id="graph-arrow" markerWidth="8" markerHeight="8" refX="7" refY="4" orient="auto"><path d="M0,0 L8,4 L0,8 z" fill="#94a3b8" /></marker></defs>
        {graph.edges.map((edge, index) => <path key={`${edge.from}-${edge.to}-${index}`}
          d={edgePath(positions[edge.from], positions[edge.to], graph.terminalNodes.includes(edge.to))}
          fill="none" stroke="#94a3b8" strokeWidth="1.5" markerEnd="url(#graph-arrow)" opacity="0.75" />)}
        {allIds.map((id) => {
          const position = positions[id]
          const terminal = graph.terminalNodes.includes(id)
          const view: RuntimeNodeView = terminal
            ? { status: cancelled ? 'degraded' : 'idle' }
            : states[id]
          const color = COLORS[view.status]
          return <g key={id} transform={`translate(${position.x},${position.y})`}>
            <rect width="105" height="44" rx="10" fill={color.fill} stroke={color.stroke} strokeWidth="2" />
            <text x="52.5" y="19" textAnchor="middle" fontSize="12" fontWeight="700" fill={color.text}>{id}</text>
            <text x="52.5" y="34" textAnchor="middle" fontSize="10" fill={color.text}>{view.status}</text>
          </g>
        })}
      </svg>
    </div>
    {degraded.length > 0 && <div className="mt-3 grid gap-2 sm:grid-cols-2">{degraded.map(([id, value]) =>
      <div key={id} className="rounded-lg border border-orange-200 bg-orange-50 px-3 py-2 text-xs text-orange-900">
        <strong>{id} 已降级</strong><p className="mt-1 break-words">{value.reason}</p>
      </div>)}</div>}
  </section>
}
