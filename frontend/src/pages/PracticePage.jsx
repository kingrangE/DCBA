import { useCallback, useEffect, useRef, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { api } from '../api/client'
import ProductNav from '../components/ProductNav'

const reportFields = [
  ['hypothesis', '어떤 트랜잭션이 주문을 막았고, 어떤 기록이 이를 뒷받침하나요?'],
  ['nextAction', '가장 먼저 확인하거나 조치할 일은 무엇인가요?'],
  ['recovery', '어떤 지표로 복구를 확인할 건가요?'],
]

const shortLabels = { briefing: '경보판', monitor: '모니터', drawer: '기록함', cabinet: '케이스', terminal: '복구 단말' }

const slowWritesGuide = (
  <a className="button button--secondary" href="/guides/slow-writes.html">저장 요청이 느려졌을 때 무엇부터 확인할까?</a>
)

export default function PracticePage() {
  const [params] = useSearchParams()
  const value = params.get('campaign') ?? ''
  const campaign = /^[a-z0-9][a-z0-9_-]{0,31}$/.test(value) ? value : ''
  return <OperationsRoom key={campaign} campaign={campaign} />
}

function OperationsRoom({ campaign }) {
  const [progress, setProgress] = useState(null)
  const [panel, setPanel] = useState('')
  const [pin, setPin] = useState('')
  const [answer, setAnswer] = useState({ hypothesis: '', nextAction: '', recovery: '' })
  const [opinion, setOpinion] = useState('')
  const [busy, setBusy] = useState('')
  const [problem, setProblem] = useState(null)
  const [debriefError, setDebriefError] = useState('')
  const [retry, setRetry] = useState(0)
  const landing = useRef(null)
  const actionPending = useRef(false)
  const dialog = useRef(null)
  const report = useRef(null)
  const submittedHere = useRef(false)

  useEffect(() => {
    if (landing.current?.retry !== retry) {
      landing.current = { retry, response: api.practice('landing', { campaign }) }
    }
    let active = true
    landing.current.response.then(
      (value) => { if (active) setProgress(value) },
      (error) => { if (active) setProblem({ action: 'landing', text: readableError(error) }) },
    )
    return () => { active = false }
  }, [campaign, retry])

  const run = useCallback(async (action, payload, needsStart = false) => {
    if (actionPending.current) return null
    actionPending.current = true
    setBusy(action)
    if (action === 'debrief') setDebriefError('')
    else setProblem(null)
    try {
      if (needsStart) setProgress(await api.practice('start', { campaign }))
      const result = await api.practice(action, payload)
      setProgress(result)
      return result
    } catch (error) {
      if (action === 'debrief') setDebriefError(readableError(error))
      else setProblem({ action, text: readableError(error) })
      return null
    } finally {
      actionPending.current = false
      setBusy('')
    }
  }, [campaign])

  useEffect(() => {
    const element = dialog.current
    if (panel && !element.open) element.showModal()
    if (!panel && element.open) element.close()
  }, [panel])

  const awaitingDebrief = Boolean(progress?.debrief && !progress.debriefViewed && !debriefError)
  useEffect(() => {
    if (!awaitingDebrief) return
    let visible = false
    const check = () => {
      if (visible && document.visibilityState === 'visible') void run('debrief')
    }
    const observer = new IntersectionObserver(([entry]) => {
      visible = entry.isIntersecting && entry.intersectionRatio >= 0.5
      check()
    }, { threshold: 0.5 })
    observer.observe(report.current)
    document.addEventListener('visibilitychange', check)
    return () => {
      observer.disconnect()
      document.removeEventListener('visibilitychange', check)
    }
  }, [awaitingDebrief, run])

  useEffect(() => {
    if (progress?.debrief && !panel && submittedHere.current) {
      submittedHere.current = false
      report.current?.focus()
    }
  }, [progress?.debrief, panel])

  const objects = progress?.roomObjects ?? []
  const found = objects.filter((item) => item.detail)
  const inspected = (id) => found.some((item) => item.id === id)
  const active = objects.find((item) => item.id === panel)
  const isDocument = active?.id === 'briefing' || active?.id === 'monitor'
  const canUnlock = active?.id === 'drawer' ? inspected('briefing') && inspected('monitor') : inspected('drawer')
  const unlockCount = Number(inspected('drawer')) + Number(inspected('cabinet'))
  const roomError = problem && ['inspect', 'unlock', 'submit'].includes(problem.action)

  function examine(item) {
    if (actionPending.current) return
    setPin('')
    setProblem(null)
    setPanel(item.id)
    if (item.status === 'available' && (item.id === 'briefing' || item.id === 'monitor')) {
      void run('inspect', { objectId: item.id }, !progress.started)
    }
  }

  async function submitReport(event) {
    event.preventDefault()
    const result = await run('submit', answer)
    if (result) {
      submittedHere.current = true
      setPanel('')
    }
  }

  return (
    <div className="app-shell">
      <a className="skip-link" href="#main-content">본문 바로가기</a>
      <header className="topbar"><div className="topbar-inner"><ProductNav /></div></header>
      <main className="operations-page" id="main-content" tabIndex={-1}>
        <header className="operations-heading">
          <div><h1>{progress?.scenario.title ?? '오늘의 추리'}</h1><p>{progress?.scenario.situation}</p></div>
          {progress && <span className="operations-duration">약 {progress.scenario.minutes}분 · 가입 없이</span>}
        </header>
        <div className="card-actions">{slowWritesGuide}</div>
        {!progress && !problem && <p role="status">운영실을 불러오는 중이에요.</p>}
        {!progress && problem && (
          <div className="notice notice--error">
            <p role="alert">{problem.text}</p>
            <button className="button button--secondary" type="button" onClick={() => { setProblem(null); setRetry(retry + 1) }}>다시 불러오기</button>
          </div>
        )}
        {progress && (
          <div className="operations-workbench">
            <section aria-label="조사할 운영실">
              <div className="operations-scene">
                <div className="operations-scene-image" aria-hidden="true" />
                {objects.map((item) => (
                  <button className={`operations-hotspot hotspot-${item.id}`} key={item.id} type="button"
                    aria-label={item.label + (item.status === 'locked' ? ', 잠김' : item.status === 'inspected' ? ', 확인함' : '')}
                    data-status={item.status} disabled={Boolean(busy)} onClick={() => examine(item)}>
                    <span className="hotspot-mark" aria-hidden="true">{item.status === 'locked' ? '' : item.status === 'inspected' ? '✓' : '+'}</span>
                    {shortLabels[item.id]}
                  </button>
                ))}
              </div>
              <p className="operations-instruction">{progress.scenario.introduction}</p>
            </section>
            <aside className="operations-journal" aria-labelledby="journal-title">
              <h2 id="journal-title">조사 기록</h2>
              <p role="status">{progress.answer ? '사건 보고 완료' : `잠금 ${unlockCount}/2 해제`}</p>
              {found.length ? (
                <ul>{found.map((item) => <li key={item.id}>
                  <button className="text-button" type="button" disabled={Boolean(busy)} onClick={() => examine(item)}>{item.label} 다시 보기</button>
                </li>)}</ul>
              ) : <p className="muted">먼저 방 안의 경보판이나 모니터를 조사해 보세요.</p>}
            </aside>
          </div>
        )}

        <dialog ref={dialog} className="operations-dialog" aria-labelledby="object-title"
          onCancel={(event) => { event.preventDefault(); setPanel('') }}>
          {active && (
            <>
              <header><h2 id="object-title">{active.label}</h2><button type="button" className="text-button" onClick={() => setPanel('')}>닫기</button></header>
              {active.detail && <pre className="operations-record">{active.detail}</pre>}
              {!active.detail && isDocument && (
                busy === 'inspect' ? <p role="status">기록을 여는 중이에요.</p>
                  : <button type="button" className="button button--secondary"
                    onClick={() => run('inspect', { objectId: active.id }, !progress.started)}>기록 열기</button>
              )}
              {active.status === 'locked' && <p>{active.guidance}</p>}
              {active.status === 'locked' && active.id !== 'terminal' && canUnlock && (
                <form className="stack-form" onSubmit={(event) => {
                  event.preventDefault()
                  void run('unlock', { objectId: active.id, code: pin })
                }}>
                  <label>네 자리 코드
                    <input className="operations-pin" inputMode="numeric" autoComplete="off" pattern="[0-9]{4}" maxLength={4}
                      value={pin} onChange={(event) => setPin(event.target.value)} required />
                  </label>
                  <button className="button button--primary" type="submit" disabled={Boolean(busy)}>잠금 풀기</button>
                </form>
              )}
              {active.id === 'terminal' && active.status === 'available' && (
                progress.answer ? <p>복구 보고를 접수했어요. 닫으면 사건 해설을 볼 수 있습니다.</p> : (
                  <form className="stack-form" onSubmit={submitReport}>
                    {reportFields.map(([key, label]) => <label key={key}>{label}
                      <textarea value={answer[key]} onChange={(event) => setAnswer({ ...answer, [key]: event.target.value })}
                        rows={2} maxLength={800} required />
                    </label>)}
                    <button className="button button--primary" type="submit" disabled={Boolean(busy)}>복구 보고 제출</button>
                  </form>
                )
              )}
              {roomError && <p className="notice notice--error" role="alert">{problem.text}</p>}
            </>
          )}
        </dialog>

        {progress?.debrief && (
          <>
            <section className="practice-panel operations-result" aria-labelledby="report-title">
              <h2 id="report-title" ref={report} tabIndex={-1}>사건 해설</h2>
              {progress.debrief.map((part) => <div className="practice-explanation" key={part.title}><h3>{part.title}</h3><p>{part.detail}</p></div>)}
              <details><summary>내 복구 보고 보기</summary><dl className="practice-answer">
                {reportFields.map(([key, label]) => <div key={key}><dt>{label}</dt><dd>{progress.answer[key]}</dd></div>)}
              </dl></details>
              <div className="card-actions">
                {slowWritesGuide}
                <Link className="button button--secondary" to={`/dashboard?q=${encodeURIComponent('잠금')}`}>잠금 관련 문제 풀기</Link>
                <Link className="button button--secondary" to={`/dashboard?q=${encodeURIComponent('트랜잭션')}`}>트랜잭션 문제 풀기</Link>
              </div>
              {debriefError && <div className="notice notice--error">
                <p role="alert">해설 도달을 기록하지 못했어요. {debriefError}</p>
                <button className="button button--secondary" type="button" onClick={() => run('debrief')}>다시 기록하기</button>
              </div>}
            </section>
            <section className="practice-panel operations-feedback" aria-labelledby="feedback-title">
              <h2 id="feedback-title">사건 플레이 의견</h2>
              {progress.interested ? <p role="status">다음 사건에 대한 관심이 기록됐어요.</p> : (
                <button className="button button--secondary" type="button" onClick={() => run('interest')}
                  disabled={Boolean(busy) || !progress.debriefViewed}>다음 사례도 풀고 싶어요</button>
              )}
              {progress.opinionSubmitted ? <p role="status">의견을 보냈어요.</p> : (
                <form className="stack-form" onSubmit={(event) => { event.preventDefault(); void run('opinion', { opinion }) }}>
                  <label>어느 부분에서 막혔나요? (선택)
                    <textarea value={opinion} onChange={(event) => setOpinion(event.target.value)} rows={2} maxLength={280} required />
                  </label>
                  <button className="button button--primary" type="submit" disabled={Boolean(busy) || !progress.debriefViewed}>의견 보내기</button>
                </form>
              )}
              {problem && ['interest', 'opinion'].includes(problem.action) && <p className="notice notice--error" role="alert">{problem.text}</p>}
            </section>
          </>
        )}
      </main>
    </div>
  )
}

function readableError(error) {
  if (error.status === 429) return '요청이 많아요. 잠시 기다린 뒤 다시 시도해 주세요.'
  if (error.status) return error.message
  return '연결을 확인하고 다시 시도해 주세요.'
}
