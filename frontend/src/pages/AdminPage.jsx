import { useEffect, useState } from 'react'
import { api } from '../api/client'
import ExercisePool from '../components/ExercisePool'
import Layout from '../components/Layout'
import { useAuth } from '../context/AuthContext'

export default function AdminPage() {
  const { expireSession } = useAuth()
  const [paused, setPaused] = useState(null)
  const [loadAttempt, setLoadAttempt] = useState(0)
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState('')

  useEffect(() => {
    let active = true
    api.automaticGenerationPause()
      .then((status) => { if (active) setPaused(status.paused) })
      .catch((failure) => {
        if (!active) return
        if (failure.status === 401) expireSession()
        else setError(failure.status === 403 ? failure.message : '자동 생성 상태를 불러오지 못했어요.')
      })
    return () => { active = false }
  }, [expireSession, loadAttempt])

  const updateAutomaticGeneration = async (enabled) => {
    setSubmitting(true)
    setError('')
    try {
      const status = await api.setAutomaticGeneration(enabled)
      setPaused(status.paused)
    } catch (failure) {
      if (failure.status === 401) expireSession()
      else {
        setPaused(null)
        setError(failure.status === 403 ? failure.message : '변경 여부를 확인하지 못했어요. 상태를 다시 확인해 주세요.')
      }
    } finally {
      setSubmitting(false)
    }
  }

  const reload = () => {
    setError('')
    setLoadAttempt((attempt) => attempt + 1)
  }

  return (
    <Layout>
      <main className="profile-page" id="main-content" tabIndex={-1}>
        <h1>관리자</h1>
        <section className="profile-card" aria-labelledby="generation-admin-title">
          <h2 id="generation-admin-title">문제 생성 설정</h2>
          <div className="stack-form">
            <p className="muted">끄면 새 자동 생성 작업만 멈춰요. 수동 요청과 이미 접수된 작업은 계속 처리돼요.</p>
            {paused !== null && (
              <label className="settings-switch">
                <span>
                  <strong>자동 문제 생성</strong>
                  <small className="muted" role="status">{submitting ? '저장 중…' : paused ? '꺼짐' : '켜짐'}</small>
                </span>
                <input type="checkbox" role="switch" aria-label="자동 문제 생성" checked={!paused}
                  disabled={submitting} onChange={(event) => updateAutomaticGeneration(event.target.checked)} />
              </label>
            )}
            {paused === null && !error && <p role="status">자동 생성 상태를 확인하는 중…</p>}
            {error && <p className="form-status form-status--error" role="alert">{error}</p>}
            {paused === null && error && <button className="button button--secondary" type="button" onClick={reload}>상태 다시 확인</button>}
          </div>
        </section>
        <ExercisePool />
      </main>
    </Layout>
  )
}
