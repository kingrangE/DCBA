import { useLocation, useNavigate } from 'react-router-dom'
import AuthShell from '../components/AuthShell'
import GoogleSignIn from '../components/GoogleSignIn'
import { problemPoolAfterAuth } from '../productRoutes'

export default function LoginPage() {
  const navigate = useNavigate()
  const { state } = useLocation()

  return (
    <AuthShell
      title="Google 계정으로 시작하세요"
      description={state?.poolSearch
        ? '로그인하면 열어 두신 문제로 바로 이동해요.'
        : '문제를 저장하고, 관심 있는 실무 사례를 받아보세요.'}
    >
      <GoogleSignIn onSuccess={() => navigate(problemPoolAfterAuth(state), { replace: true })} />
      <a className="auth-guide-link" href="/guides/slow-writes.html">실무 가이드 둘러보기</a>
    </AuthShell>
  )
}
