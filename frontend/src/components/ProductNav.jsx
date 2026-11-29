import { NavLink } from 'react-router-dom'
import { practicePath } from '../productRoutes'

export default function ProductNav() {
  return (
    <>
      <NavLink className="wordmark" to={practicePath} aria-label="DCBA 홈">DCBA</NavLink>
      <nav className="main-nav product-nav" aria-label="학습 메뉴">
        <NavLink to={practicePath}>오늘의 추리</NavLink>
        <NavLink to="/dashboard">문제 풀</NavLink>
      </nav>
    </>
  )
}
