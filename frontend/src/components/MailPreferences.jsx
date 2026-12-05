import { useEffect, useState } from 'react'
import { request } from '../api/client'
import GoogleSignIn from './GoogleSignIn'

const days = ['월', '화', '수', '목', '금', '토', '일']
const sectors = {
  COMPUTER_ARCHITECTURE: '컴퓨터 구조', OPERATING_SYSTEM: '운영체제', COMPUTER_NETWORK: '네트워크',
  DATABASE: '데이터베이스', DATA_STRUCTURE: '자료구조', ALGORITHM: '알고리즘',
}
const path = '/api/users/me/mail-preferences'

export default function MailPreferences({ user }) {
  const [settings, setSettings] = useState(null)
  const [pending, setPending] = useState(false)
  const [status, setStatus] = useState('')
  const [error, setError] = useState('')
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    let active = true
    if (user.googleLinked && user.googleEmail) request(path).then(data => {
      if (!active) return
      setSettings({ ...data, counts: data.counts.map(count => count > 0 ? 1 : 0) })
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

  async function save(event) {
    event.preventDefault()
    clearFeedback()
    const { enabled, subjects, counts } = settings
    if (enabled && (!subjects.length || !counts.some(Boolean))) {
      setError(!subjects.length ? '받고 싶은 분야를 하나 이상 선택해 주세요.' : '받을 요일을 하나 이상 선택해 주세요.')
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
          <p className="muted">선택한 요일마다 관심 분야의 실무 가이드 한 편을 받아보세요.</p>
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
                <legend>받을 요일</legend>
                <div className="mail-days-heading">
                  <p className="muted mail-hint">선택한 요일 오전 9시부터 발송해요. (한국 시간)</p>
                  <button type="button" className="text-button"
                    onClick={() => change({ counts: days.map(() => 1) })}>매일 선택</button>
                </div>
                <div className="mail-weekdays">
                  {days.map((day, index) => <label key={day}>
                    <input type="checkbox" aria-label={day + '요일'} checked={settings.counts[index] > 0}
                      onChange={event => change({ counts: settings.counts.map((count, i) =>
                        i === index ? Number(event.target.checked) : count) })} />
                    <span>{day}</span>
                  </label>)}
                </div>
              </fieldset>
              <p className="muted mail-hint">아직 받지 않은 새 사례가 없으면 그날은 건너뛰어요.</p>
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
