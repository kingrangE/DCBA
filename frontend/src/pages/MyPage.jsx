import MailPreferences from '../components/MailPreferences'
import Layout from '../components/Layout'
import { useAuth } from '../context/AuthContext'

export default function MyPage() {
  const { user } = useAuth()

  return (
    <Layout>
      <main className="profile-page" id="main-content" tabIndex={-1}>
        <section className="profile-intro">
          <h1>계정 설정</h1>
          <dl>
            <div><dt>닉네임</dt><dd>{user.name}</dd></div>
            <div><dt>가입일</dt><dd>{user.createdAt ? new Date(user.createdAt).toLocaleDateString('ko-KR') : '정보 없음'}</dd></div>
          </dl>
        </section>
        <MailPreferences user={user} />
      </main>
    </Layout>
  )
}
