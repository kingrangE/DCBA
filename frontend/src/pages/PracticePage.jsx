import { useCallback, useEffect, useRef, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { api } from '../api/client'
import ProductNav from '../components/ProductNav'

const answerFields = [
  ['hypothesis', '원인 가설과 근거'],
  ['nextAction', '다음에 확인할 것 또는 대응'],
  ['recovery', '정상화 판단 기준'],
]

export default function PracticePage() {
  const [params] = useSearchParams()
  const value = params.get('campaign') ?? ''
  const campaign = /^[a-z0-9][a-z0-9_-]{0,31}$/.test(value) ? value : ''
  return <OrderLatencyPractice key={campaign} campaign={campaign} />
}

function OrderLatencyPractice({ campaign }) {
  const [progress, setProgress] = useState(null)
  const [busy, setBusy] = useState('')
  const [error, setError] = useState(null)
  const [debriefError, setDebriefError] = useState('')
  const [initialHypothesis, setInitialHypothesis] = useState('')
  const [answer, setAnswer] = useState({ hypothesis: '', nextAction: '', recovery: '' })
  const [opinion, setOpinion] = useState('')
  const [loadAttempt, setLoadAttempt] = useState(0)
  const loading = useRef(null)
  const activeAction = useRef('')
  const focusStage = useRef(null)
  const investigation = useRef(null)
  const debrief = useRef(null)
  const interestConfirmation = useRef(null)
  const opinionConfirmation = useRef(null)
  const openedClues = useRef(new Map())

  useEffect(() => {
    if (loading.current?.attempt !== loadAttempt) {
      loading.current = { attempt: loadAttempt, result: api.practice('landing', { campaign }) }
    }
    let current = true
    loading.current.result
      .then((result) => { if (current) setProgress(result) })
      .catch((failure) => { if (current) setError({ action: 'landing', text: message(failure) }) })
    return () => { current = false }
  }, [campaign, loadAttempt])

  const run = useCallback(async (action, payload) => {
    if (activeAction.current) return
    activeAction.current = action
    setBusy(action)
    if (action === 'debrief') setDebriefError('')
    else setError(null)
    try {
      const result = await api.practice(action, payload)
      focusStage.current = { action, clueId: payload?.clueId }
      setProgress(result)
    } catch (failure) {
      if (action === 'debrief') setDebriefError(message(failure))
      else setError({ action, text: message(failure), refresh: failure.status === 409 })
    } finally {
      activeAction.current = ''
      setBusy('')
    }
  }, [])

  useEffect(() => {
    const { action, clueId } = focusStage.current ?? {}
    if (action === 'start') investigation.current?.focus()
    if (action === 'clue') openedClues.current.get(clueId)?.focus()
    if (action === 'submit') debrief.current?.focus()
    if (action === 'interest') interestConfirmation.current?.focus()
    if (action === 'opinion') opinionConfirmation.current?.focus()
    focusStage.current = null
  }, [progress])

  const awaitingDebrief = Boolean(progress?.debrief && !progress.debriefViewed && !debriefError)
  useEffect(() => {
    if (!awaitingDebrief) return
    let visible = false
    const recordIfVisible = () => {
      if (visible && document.visibilityState === 'visible') void run('debrief')
    }
    const observer = new IntersectionObserver(([entry]) => {
      visible = entry.isIntersecting && entry.intersectionRatio >= 0.5
      recordIfVisible()
    }, { threshold: 0.5 })
    observer.observe(debrief.current)
    document.addEventListener('visibilitychange', recordIfVisible)
    return () => {
      observer.disconnect()
      document.removeEventListener('visibilitychange', recordIfVisible)
    }
  }, [awaitingDebrief, run])

  const reload = () => {
    setError(null)
    setDebriefError('')
    setProgress(null)
    setLoadAttempt((previous) => previous + 1)
  }

  const failureNotice = error && (
    <div className="notice notice--error">
      <p role="alert">{error.text}</p>
      {(error.action === 'landing' || error.refresh) && (
        <button type="button" className="button button--secondary" onClick={reload}>다시 불러오기</button>
      )}
    </div>
  )
  const hypotheses = progress?.scenario.hypotheses ?? []
  const recordedHypothesis = hypotheses.find(({ id }) => id === progress.initialHypothesis)?.label

  return (
    <div className="app-shell">
      <a className="skip-link" href="#main-content">본문 바로가기</a>
      <header className="topbar">
        <div className="topbar-inner"><ProductNav /></div>
      </header>
      <main className="practice-page" id="main-content" tabIndex={-1}>
        <section className={`practice-intro ${progress && !progress.started ? 'practice-intro--briefing' : ''}`} aria-labelledby="practice-title">
          {progress && <p className="practice-meta">대표 사건 <span>약 {progress.scenario.minutes}분 · 가입 없이</span></p>}
          <h1 id="practice-title">{progress?.scenario.title ?? '오늘의 추리'}</h1>
          {progress && !progress.started && <p>{progress.scenario.introduction}</p>}
          {!progress && !error && <p role="status" className="muted">체험을 불러오는 중이에요.</p>}
          {!progress && failureNotice}
          {progress && !progress.started && (
            <>
              <dl className="incident-metrics">
                <div><dt>평소 p95</dt><dd>180<small> ms</small></dd></div>
                <div><dt>현재 p95</dt><dd>1.8<small> 초</small></dd></div>
              </dl>
              <p className="field-help">p95는 요청의 95%가 완료된 시간이에요. 현재 요청률은 평소와 비슷합니다.</p>
              {failureNotice}
              <form className="stack-form" onSubmit={(event) => {
                event.preventDefault()
                void run('start', { campaign, initialHypothesis })
              }}>
                <fieldset className="hypothesis-picker">
                  <legend>어떤 원인이 먼저 떠오르나요?</legend>
                  {hypotheses.map(({ id, label }) => (
                    <label key={id}>
                      <input type="radio" name="initialHypothesis" value={id} required checked={initialHypothesis === id}
                        disabled={Boolean(busy)} onChange={() => setInitialHypothesis(id)} />
                      {label}
                    </label>
                  ))}
                </fieldset>
                <button type="submit" className="button button--primary" disabled={Boolean(busy)}>
                  {busy === 'start' ? '시작하는 중…' : '조사 시작'}
                </button>
              </form>
            </>
          )}
        </section>

        {progress?.started && (
          <>
            <section className="practice-panel" aria-labelledby="investigation-title">
              <h2 id="investigation-title" ref={investigation} tabIndex={-1}>증거 조사</h2>
              <p>{progress.scenario.situation}</p>
              {recordedHypothesis && !progress.answer && <p className="field-help">초기 가설 · <strong>{recordedHypothesis}</strong></p>}
              {!progress.answer && (
                <p className="practice-remaining" role="status">남은 조사 횟수 <strong>{progress.remainingClues}회</strong> / {progress.scenario.clueLimit}회</p>
              )}
              {error?.action === 'clue' && failureNotice}
              <ul className="practice-clues">
                {progress.clues.map((clue) => (
                  <li key={clue.id}>
                    {clue.detail ? (
                      <details open>
                        <summary ref={(node) => {
                          if (node) openedClues.current.set(clue.id, node)
                          else openedClues.current.delete(clue.id)
                        }}>{clue.title}<span>확인한 단서</span></summary>
                        <p>{clue.detail}</p>
                      </details>
                    ) : (
                      <button type="button" className="practice-clue-button" aria-disabled={Boolean(busy) || Boolean(progress.answer) || progress.remainingClues === 0}
                        onClick={() => {
                          if (!busy && !progress.answer && progress.remainingClues > 0) run('clue', { clueId: clue.id })
                        }}>
                        {clue.title}<span>{progress.answer || progress.remainingClues === 0 ? '열지 않은 단서' : '열기'}</span>
                      </button>
                    )}
                  </li>
                ))}
              </ul>
            </section>

            {!progress.answer && (
              <section className="practice-panel" aria-labelledby="answer-title">
                <h2 id="answer-title">추리 제출</h2>
                <p className="muted">어떤 단서가 가설을 뒷받침하거나 바꾸었나요? 근거가 부족하다면 다음에 보고 싶은 자료를 적어도 좋아요.</p>
                <form className="stack-form" onSubmit={(event) => { event.preventDefault(); void run('submit', answer) }}>
                  {answerFields.map(([field, label]) => (
                    <label key={field}>{label}
                      <textarea value={answer[field]} maxLength={800} rows={3} required
                        onChange={(event) => setAnswer({ ...answer, [field]: event.target.value })} />
                    </label>
                  ))}
                  {error?.action === 'submit' && failureNotice}
                  <button className="button button--primary" disabled={Boolean(busy)}>
                    {busy === 'submit' ? '제출하는 중…' : '답안 제출하고 해설 보기'}
                  </button>
                </form>
              </section>
            )}
          </>
        )}

        {progress?.debrief && (
          <section className="practice-panel practice-debrief" aria-labelledby="debrief-title">
            <h2 id="debrief-title" ref={debrief} tabIndex={-1}>사건 해설</h2>
            <dl className="practice-answer deduction-summary">
              {recordedHypothesis && <div><dt>처음 세운 가설</dt><dd>{recordedHypothesis}</dd></div>}
              <div><dt>확인한 단서</dt><dd>{progress.clues.filter((clue) => clue.detail).map((clue) => clue.title).join(' · ') || '열어본 단서 없음'}</dd></div>
              {answerFields.map(([field, label]) => <div key={field}><dt>{label}</dt><dd>{progress.answer[field]}</dd></div>)}
            </dl>
            <h3>증거로 좁혀 본 원인과 대응</h3>
            {progress.debrief.map((part) => (
              <div className="practice-explanation" key={part.title}><h4>{part.title}</h4><p>{part.detail}</p></div>
            ))}
            <div className="card-actions">
              <Link className="button button--secondary" to={{ pathname: '/dashboard', search: '?' + new URLSearchParams({ q: '잠금' }) }}>잠금 관련 문제 풀기</Link>
              <Link className="button button--secondary" to={{ pathname: '/dashboard', search: '?' + new URLSearchParams({ q: '트랜잭션' }) }}>트랜잭션 문제 풀기</Link>
            </div>
            {debriefError && (
              <div className="notice notice--error">
                <p role="alert">해설 도달을 기록하지 못했어요. {debriefError}</p>
                <button type="button" className="button button--secondary" disabled={Boolean(busy)} onClick={() => run('debrief')}>
                  다시 기록하기
                </button>
              </div>
            )}
          </section>
        )}

        {progress?.debrief && (
          <>
            <section className="practice-panel" aria-labelledby="interest-title">
              <h2 id="interest-title">다음 사례에 관심 있나요?</h2>
              {progress.interested ? (
                <p ref={interestConfirmation} tabIndex={-1} role="status" className="notice notice--success">관심이 기록됐어요.</p>
              ) : (
                <>
                  {error?.action === 'interest' && failureNotice}
                  {!progress.debriefViewed && <p className="field-help">사건 해설을 본 뒤 관심을 남길 수 있어요.</p>}
                  <button type="button" className="button button--primary" disabled={Boolean(busy) || !progress.debriefViewed}
                    onClick={() => run('interest')}>
                    {busy === 'interest' ? '기록하는 중…' : '다음 사례도 풀고 싶어요'}
                  </button>
                </>
              )}
            </section>

            <section className="practice-panel" aria-labelledby="opinion-title">
              <h2 id="opinion-title">체험 의견</h2>
              {progress.opinionSubmitted ? (
                <p ref={opinionConfirmation} tabIndex={-1} role="status" className="notice notice--success">의견을 보냈어요.</p>
              ) : (
                <form className="stack-form" onSubmit={(event) => { event.preventDefault(); void run('opinion', { opinion }) }}>
                  <label>체험을 개선할 의견 (선택, 최대 280자)
                    <textarea rows={3} maxLength={280} required readOnly={busy === 'opinion'}
                      value={opinion} onChange={(event) => setOpinion(event.target.value)} />
                  </label>
                  {error?.action === 'opinion' && failureNotice}
                  {!progress.debriefViewed && <p className="field-help">사건 해설을 본 뒤 의견을 보낼 수 있어요.</p>}
                  <button className="button button--primary" disabled={Boolean(busy) || !progress.debriefViewed}>
                    {busy === 'opinion' ? '보내는 중…' : '의견 보내기'}
                  </button>
                </form>
              )}
            </section>
          </>
        )}
      </main>
    </div>
  )
}

function message(failure) {
  if (failure.status === 429) return '요청이 많아요. 잠시 기다린 뒤 다시 시도해 주세요.'
  if (failure.status) return failure.message
  return '연결을 확인하고 다시 시도해 주세요.'
}
