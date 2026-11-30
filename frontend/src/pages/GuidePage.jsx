import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import Markdown from 'react-markdown'
import remarkGfm from 'remark-gfm'
import { request } from '../api/client'

export default function GuidePage() {
  const { exerciseId } = useParams()
  const [result, setResult] = useState(null)

  useEffect(() => {
    let active = true
    request('/api/guides/' + encodeURIComponent(exerciseId))
      .then(guide => { if (active) setResult({ id: exerciseId, guide }) })
      .catch(error => { if (active) setResult({ id: exerciseId, error: error.status === 404 ? '공개된 글을 찾을 수 없어요.' : '글을 불러오지 못했어요.' }) })
    return () => { active = false }
  }, [exerciseId])
  const { guide, error } = result?.id === exerciseId ? result : {}
  useEffect(() => {
    if (guide) document.title = guide.title + ' · DCBA'
    return () => { document.title = 'DCBA · Daily CS' }
  }, [guide])
  return <div className="published-guide">
    <a className="skip-link" href="#guide-body">본문 바로가기</a>
    <header className="topbar"><div className="topbar-inner"><a className="wordmark" href="/">DCBA</a><Link to="/dashboard">문제 풀</Link><Link to="/mypage">메일 설정</Link></div></header>
    <main id="guide-body" tabIndex={-1}>
      {error ? <p role="alert">{error}</p> : !guide ? <p role="status">글을 불러오는 중…</p> : <>
        <header className="published-intro"><h1>{guide.title}</h1><p>{guide.summary}</p></header>
        <article><Markdown skipHtml remarkPlugins={[remarkGfm]}>{guide.body}</Markdown></article>
        <nav aria-label="이어서 학습"><Link className="button button--primary" to={'/dashboard?exerciseId=' + guide.exerciseId}>문제 풀에서 관련 문제 열기</Link><Link to="/mypage">관심 분야의 실무 사례 받기</Link></nav>
      </>}
      <a href="/guides/slow-writes.html">다른 실무 가이드 읽기</a>
    </main>
  </div>
}
