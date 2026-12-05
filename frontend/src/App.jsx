import { Navigate, Route, Routes, useLocation } from 'react-router-dom'
import { AuthProvider, useAuth } from './context/AuthContext'
import AdminPage from './pages/AdminPage'
import DashboardPage from './pages/DashboardPage'
import GenerationRequestsPage from './pages/GenerationRequestsPage'
import LoginPage from './pages/LoginPage'
import MyPage from './pages/MyPage'
import { useEffect } from 'react'
import GuidePage from './pages/GuidePage'
import LinkedExercisePage from './pages/LinkedExercisePage'
import { problemPoolAfterAuth } from './productRoutes'

function ProtectedRoute({ children, admin = false }) {
  const { user, loading } = useAuth()
  const { pathname, search } = useLocation()
  if (loading) return <div className="screen-loader">DCBA를 불러오는 중...</div>
  if (!user) return <Navigate to="/login" replace state={{ poolSearch: search, settings: pathname === '/mypage' }} />
  if (admin && user.admin !== true) return <Navigate to="/dashboard" replace />
  return children
}

function GuestRoute({ children }) {
  const { user, loading } = useAuth()
  const { state } = useLocation()
  if (loading) return <div className="screen-loader">DCBA를 불러오는 중...</div>
  return user ? <Navigate to={problemPoolAfterAuth(state)} replace /> : children
}

function AccountRoutes() {
  return (
    <Routes>
      <Route path="/" element={<SessionHome />} />
      <Route path="/login" element={<GuestRoute><LoginPage /></GuestRoute>} />
      <Route path="/signup" element={<Navigate to="/login" replace />} />
      <Route path="/dashboard" element={<ProtectedRoute><PoolRoute /></ProtectedRoute>} />
      <Route path="/generation-requests/:requestId" element={<ProtectedRoute><GenerationRequestsPage /></ProtectedRoute>} />
      <Route path="/generation-requests" element={<Navigate to="/dashboard" replace />} />
      <Route path="/mypage" element={<ProtectedRoute><MyPage /></ProtectedRoute>} />
      <Route path="/admin" element={<ProtectedRoute admin><AdminPage /></ProtectedRoute>} />
      <Route path="*" element={<Navigate to="/dashboard" replace />} />
    </Routes>
  )
}

export default function App() {
  return (
    <Routes>
      <Route path="/practice/*" element={<HomeRedirect />} />
      <Route path="/guides/:exerciseId" element={<GuidePage />} />
      <Route path="*" element={<AuthProvider><AccountRoutes /></AuthProvider>} />
    </Routes>
  )
}

function PoolRoute() {
  const { search } = useLocation()
  const id = new URLSearchParams(search).get('exerciseId')
  return id === null ? <DashboardPage /> : <LinkedExercisePage key={id} id={id} />
}

function SessionHome() {
  const { user, loading } = useAuth()
  if (loading) return <div className="screen-loader">DCBA를 불러오는 중...</div>
  return user ? <Navigate to="/dashboard" replace /> : <HomeRedirect />
}

function HomeRedirect() {
  useEffect(() => { window.location.replace('/guides/slow-writes.html' + window.location.hash) }, [])
  return <a href="/guides/slow-writes.html">실무 가이드 열기</a>
}
