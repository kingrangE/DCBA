import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import Layout from '../components/Layout'
import ExerciseCard from '../components/ExerciseCard'
import { api } from '../api/client'
import { useAuth } from '../context/AuthContext'

export default function LinkedExercisePage({ id }) {
  const [exercise, setExercise] = useState(null)
  const [error, setError] = useState('')
  const [pending, setPending] = useState('')
  const { expireSession } = useAuth()

  useEffect(() => {
    let active = true
    api.exercise(id).then(item => { if (active) setExercise(item) }).catch(err => {
      if (!active) return
      if (err.status === 401) expireSession()
      else setError(err.status === 404 ? '이 문제는 문제 풀에서 삭제됐어요.' : '문제를 불러오지 못했어요.')
    })
    return () => { active = false }
  }, [id, expireSession])

  async function changePreference(item, key) {
    const enabled = item[key]
    const toggle = key === 'saved' ? (enabled ? api.unsave : api.save) : (enabled ? api.unban : api.ban)
    setPending(key)
    try {
      await toggle(item.id)
      setExercise({ ...item, [key]: !item[key] })
    } catch (err) {
      if (err.status === 401) expireSession()
      throw err
    } finally { setPending('') }
  }

  return <Layout><main className="profile-page" id="main-content" tabIndex={-1}>
    <Link to="/dashboard">문제 풀 전체 보기</Link><h1>관련 문제</h1>
    {error ? <p role="alert">{error}</p> : exercise
      ? <ExerciseCard exercise={exercise} pending={pending} onChangePreference={changePreference} />
      : <p role="status">문제를 불러오는 중…</p>}
  </main></Layout>
}
