import { useState } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import AuthShell from '../components/AuthShell'
import GoogleSignIn from '../components/GoogleSignIn'
import { useAuth } from '../context/AuthContext'
import { problemPoolAfterAuth } from '../productRoutes'

export default function LoginPage() {
  const { login } = useAuth()
  const navigate = useNavigate()
  const { state } = useLocation()
  const [form, setForm] = useState({ name: '', password: '' })
  const [error, setError] = useState('')
  const [submitting, setSubmitting] = useState(false)

  const submit = async (event) => {
    event.preventDefault()
    setSubmitting(true)
    setError('')
    try {
      await login(form)
      navigate(problemPoolAfterAuth(state), { replace: true })
    } catch (requestError) {
      if (requestError.status === 401) setError('닉네임과 비밀번호를 확인해 주세요.')
      else setError(requestError.status ? requestError.message : '로그인 요청에 실패했어요. 연결을 확인한 뒤 다시 시도해 주세요.')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <AuthShell
      title="로그인"
      description={state?.poolSearch ? '로그인하면 선택한 주제의 문제를 바로 볼 수 있어요.' : '처음 오셨다면 Google 계정으로 시작하세요.'}
    >
      <GoogleSignIn onSuccess={() => navigate(problemPoolAfterAuth(state), { replace: true })} />
      <p className="field-help">기존 닉네임 계정으로 로그인</p>
      <form className="stack-form" onSubmit={submit}>
        <label>닉네임<input name="name" required readOnly={submitting} autoComplete="username" autoCapitalize="none" value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} /></label>
        <label>비밀번호<input name="password" required readOnly={submitting} type="password" autoComplete="current-password" value={form.password} onChange={(e) => setForm({ ...form, password: e.target.value })} /></label>
        {error && <p className="form-status form-status--error" role="alert">{error}</p>}
        <button className="button button--primary button--wide" disabled={submitting} type="submit">{submitting ? '로그인 중…' : '로그인'}</button>
      </form>
    </AuthShell>
  )
}
