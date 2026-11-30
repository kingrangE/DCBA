import { NavLink } from 'react-router-dom'

export default function ProductNav() {
  return (
    <>
      <NavLink className="wordmark" to="/" aria-label="DCBA 홈">DCBA</NavLink>
      <nav className="main-nav product-nav" aria-label="학습 메뉴">
        <NavLink to="/">실무 가이드</NavLink>
        <NavLink to="/dashboard">문제 풀</NavLink>
      </nav>
    </>
  )
}
