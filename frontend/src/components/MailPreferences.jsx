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
  const [mode, setMode] = useState('daily')
  const [pending, setPending] = useState(false)
  const [status, setStatus] = useState('')
  const [error, setError] = useState('')
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    let active = true
    if (user.googleLinked) request(path).then(data => {
      if (!active) return
      setSettings(data)
      setMode(new Set(data.counts).size === 1 ? 'daily' : 'weekly')
      setError('')
    }).catch(() => { if (active) setError('메일 설정을 불러오지 못했어요.') })
    return () => { active = false }
  }, [user.googleLinked, attempt])

  function change(values) {
    setSettings(current => ({ ...current, ...values }))
    setStatus('')
    setError('')
  }

  async function save(event) {
    event.preventDefault()
    if (settings.enabled && (!settings.subjects.length || !settings.counts.some(Boolean))) {
      setError('받을 분야와 한 문제 이상 받을 요일을 선택해 주세요.')
      return
    }
    setPending(true)
    setError('')
    setStatus('')
    try {
      const { enabled, counts, subjects } = settings
      const saved = await request(path, { method: 'PUT', body: JSON.stringify({ enabled, counts, subjects }) })
      setSettings(saved ?? settings)
      setStatus(enabled ? '메일 수신 설정을 저장했어요.' : '메일 수신을 중지했어요.')
    } catch (err) {
      setError(err.status ? err.message : '저장 여부를 확인할 수 없어요. 연결을 확인해 주세요.')
    } finally { setPending(false) }
  }

  function countSelect(label, count, update) {
    return <label key={label} className="count-row">{label}<select value={count} onChange={e => update(Number(e.target.value))}>
      {Array.from({ length: 11 }, (_, i) => <option key={i} value={i}>{i ? i + '문제' : '받지 않음'}</option>)}
    </select></label>
  }

  return <section className="profile-card mail-settings"><h2>실무 가이드 메일</h2>
    {!user.googleLinked ? <><p>Google 계정을 연결하면 관심 분야와 받을 요일을 선택할 수 있어요.</p><GoogleSignIn /></>
      : !user.googleEmail ? <p>메일은 Google에서 소유권을 확인한 Gmail 또는 Google Workspace 주소로 받을 수 있어요.</p>
      : !settings ? <>{error ? <><p role="alert">{error}</p><button type="button" className="text-button" onClick={() => setAttempt(attempt + 1)}>다시 불러오기</button></> : <p role="status">설정을 불러오는 중…</p>}</>
      : <form onSubmit={save}><fieldset disabled={pending} className="mail-fields">
        <label className="mail-consent"><input type="checkbox" checked={settings.enabled} onChange={e => change({ enabled: e.target.checked })} />실무 가이드 메일 수신에 동의합니다</label>
        <p className="muted">{user.googleEmail} · 한국 시간 오전 9시부터 발송해요.</p>
        <fieldset><legend>받고 싶은 분야</legend><div className="subject-choices">{Object.entries(sectors).map(([value, label]) =>
          <label key={value}><input type="checkbox" checked={settings.subjects.includes(value)} onChange={e => change({ subjects: e.target.checked ? [...settings.subjects, value] : settings.subjects.filter(item => item !== value) })} />{label}</label>
        )}</div></fieldset>
        <fieldset><legend>받는 일정</legend><div className="subject-choices">
          <label><input type="radio" name="schedule" checked={mode === 'daily'} onChange={() => { setMode('daily'); change({ counts: Array(7).fill(settings.counts.find(Boolean) || 1) }) }} />매일 같은 분량</label>
          <label><input type="radio" name="schedule" checked={mode === 'weekly'} onChange={() => setMode('weekly')} />요일별로 설정</label></div>
          {mode === 'daily' ? countSelect('하루에', settings.counts[0], n => change({ counts: Array(7).fill(n) })) :
            days.map((day, index) => countSelect(day + '요일', settings.counts[index], n => change({ counts: settings.counts.map((v, i) => i === index ? n : v) })))}
        </fieldset>
        <p className="muted">선택한 분야에서 처음 받는 사례를 골라요. 새 사례가 부족한 날에는 설정한 수보다 적게 받을 수 있어요.</p>
        {error && <p role="alert" className="form-status form-status--error">{error}</p>}
        {status && <p role="status" className="form-status form-status--success">{status}</p>}
        <button className="button button--primary" disabled={pending}>{pending ? '저장 중…' : '메일 설정 저장'}</button>
      </fieldset></form>}
  </section>
}
