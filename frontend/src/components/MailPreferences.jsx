import { useEffect, useState } from 'react'
import { request } from '../api/client'
import GoogleSignIn from './GoogleSignIn'

const days = ['월', '화', '수', '목', '금', '토', '일']
const sectors = {
  COMPUTER_ARCHITECTURE: '컴퓨터 구조', OPERATING_SYSTEM: '운영체제', COMPUTER_NETWORK: '네트워크',
  DATABASE: '데이터베이스', DATA_STRUCTURE: '자료구조', ALGORITHM: '알고리즘',
}
const path = '/api/users/me/mail-preferences'

function CountSelect({ label, count, update, allowZero }) {
  return (
    <label className="count-row">
      {label}
      <select value={count} onChange={event => update(Number(event.target.value))}>
        {allowZero && <option value={0}>받지 않음</option>}
        {Array.from({ length: 10 }, (_, index) => <option key={index + 1} value={index + 1}>{index + 1}문제</option>)}
      </select>
    </label>
  )
}

export default function MailPreferences({ user }) {
  const [settings, setSettings] = useState(null)
  const [mode, setMode] = useState('shared')
  const [sharedDays, setSharedDays] = useState([])
  const [sharedCount, setSharedCount] = useState(1)
  const [customCounts, setCustomCounts] = useState(null)
  const [pending, setPending] = useState(false)
  const [status, setStatus] = useState('')
  const [error, setError] = useState('')
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    let active = true
    if (user.googleLinked && user.googleEmail) request(path).then(data => {
      if (!active) return
      setSettings(data)
      const scheduledCounts = data.counts.filter(Boolean)
      const hasDifferentCounts = new Set(scheduledCounts).size > 1
      setMode(hasDifferentCounts ? 'custom' : 'shared')
      setSharedDays(data.counts.map(Boolean))
      setSharedCount(scheduledCounts[0] ?? 1)
      setCustomCounts(hasDifferentCounts ? data.counts : null)
      setError('')
    }).catch(() => { if (active) setError('메일 설정을 불러오지 못했어요.') })
    return () => { active = false }
  }, [user.googleLinked, user.googleEmail, attempt])

  function clearFeedback() {
    setStatus('')
    setError('')
  }

  function change(values) {
    setSettings(current => ({ ...current, ...values }))
    clearFeedback()
  }

  const sharedCounts = sharedDays.map(selected => selected ? sharedCount : 0)
  const dayCounts = customCounts ?? sharedCounts

  async function save(event) {
    event.preventDefault()
    clearFeedback()
    const { enabled, subjects } = settings
    const counts = enabled ? (mode === 'shared' ? sharedCounts : dayCounts) : settings.counts
    if (enabled && (!subjects.length || !counts.some(Boolean))) {
      setError(!subjects.length ? '받고 싶은 분야를 하나 이상 선택해 주세요.' : '한 문제 이상 받을 요일을 선택해 주세요.')
      return
    }
    setPending(true)
    try {
      const next = { enabled, counts, subjects }
      const saved = await request(path, { method: 'PUT', body: JSON.stringify(next) })
      setSettings(saved ?? next)
      setStatus(enabled ? '메일 설정을 저장했어요.' : '메일 수신을 중지했어요.')
    } catch (err) {
      setError(err.status ? err.message : '저장 여부를 확인할 수 없어요. 연결을 확인해 주세요.')
    } finally {
      setPending(false)
    }
  }

  return (
    <section className="profile-card mail-settings" aria-labelledby="mail-title">
      <header className="mail-heading">
        <span className="mail-heading-icon" aria-hidden="true" />
        <div>
          <h2 id="mail-title">실무 가이드 메일</h2>
          <p className="muted">관심 분야의 실무 사례를 원하는 요일에 받아보세요.</p>
        </div>
      </header>

      {!user.googleLinked ? <div className="mail-message"><p>Google 계정을 연결하면 메일을 받을 수 있어요.</p><GoogleSignIn /></div>
        : !user.googleEmail ? <p className="mail-message">Google이 소유권을 확인한 Gmail 또는 Google Workspace 주소로 받을 수 있어요.</p>
        : !settings ? <div className="mail-message">
          {error ? <><p role="alert">{error}</p><button type="button" className="button button--secondary" onClick={() => { clearFeedback(); setAttempt(attempt + 1) }}>다시 불러오기</button></>
            : <p role="status">설정을 불러오는 중…</p>}
        </div>
        : <form onSubmit={save}>
          <fieldset disabled={pending} className="mail-fields" aria-label="메일 수신 설정">
            <label className="settings-switch">
              <span><strong>메일 받기</strong><small className="muted">{user.googleEmail}</small></span>
              <input type="checkbox" role="switch" aria-label="메일 받기" checked={settings.enabled} onChange={event => change({ enabled: event.target.checked })} />
            </label>

            {settings.enabled && <>
              <fieldset className="mail-section">
                <legend>관심 분야</legend>
                <div className="mail-choices">
                  {Object.entries(sectors).map(([value, label]) =>
                    <label key={value}><input type="checkbox" checked={settings.subjects.includes(value)}
                      onChange={event => change({ subjects: event.target.checked ? [...settings.subjects, value] : settings.subjects.filter(item => item !== value) })} />{label}</label>)}
                </div>
              </fieldset>
              <fieldset className="mail-section">
                <legend>받는 일정</legend>
                <p className="muted mail-hint">선택한 요일의 오전 9시부터 발송해요. (한국 시간)</p>
                <div className="mail-modes">
                  <label><input type="radio" name="schedule" checked={mode === 'shared'} onChange={() => { setMode('shared'); clearFeedback() }} />같은 분량</label>
                  <label><input type="radio" name="schedule" checked={mode === 'custom'} onChange={() => { setMode('custom'); clearFeedback() }} />요일마다 다르게</label>
                </div>
                {mode === 'shared' && <div className="mail-days">
                  <div className="mail-days-heading">
                    <span id="mail-weekday-label">받을 요일</span>
                    <button type="button" className="text-button" onClick={() => {
                      setSharedDays(days.map(() => true))
                      clearFeedback()
                    }}>매일 선택</button>
                  </div>
                  <div className="mail-weekdays" role="group" aria-labelledby="mail-weekday-label">
                    {days.map((day, index) => <label key={day}>
                      <input type="checkbox" aria-label={day + '요일'} checked={sharedDays[index] ?? false}
                        onChange={event => {
                          setSharedDays(sharedDays.map((selected, i) => i === index ? event.target.checked : selected))
                          clearFeedback()
                        }} />
                      <span>{day}</span>
                    </label>)}
                  </div>
                </div>}
                <div className="mail-counts">
                  {mode === 'shared'
                    ? <CountSelect label="선택한 요일마다" count={sharedCount} update={n => { setSharedCount(n); clearFeedback() }} />
                    : days.map((day, index) => <CountSelect key={day} label={day + '요일'} count={dayCounts[index]} allowZero
                        update={n => {
                          setCustomCounts(dayCounts.map((count, i) => i === index ? n : count))
                          clearFeedback()
                        }} />)}
                </div>
              </fieldset>
              <p className="muted mail-hint">이미 받은 사례는 다시 보내지 않아요. 새 사례가 부족한 날에는 적게 보낼 수 있어요.</p>
            </>}

            <div className="mail-footer">
              {error && <p role="alert" className="form-status form-status--error">{error}</p>}
              {status && <p role="status" className="form-status form-status--success">{status}</p>}
              <button className="button button--primary" type="submit">{pending ? '저장 중…' : '메일 설정 저장'}</button>
            </div>
          </fieldset>
        </form>}
    </section>
  )
}
