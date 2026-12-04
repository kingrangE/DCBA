import { useEffect, useRef, useState } from 'react'
import { api } from '../api/client'
import { useAuth } from '../context/AuthContext'

let scriptPromise
function googleIdentity() {
  if (window.google?.accounts?.id) return Promise.resolve(window.google.accounts.id)
  if (!scriptPromise) {
    scriptPromise = new Promise((resolve, reject) => {
      const script = document.createElement('script')
      script.src = 'https://accounts.google.com/gsi/client'
      script.async = true
      script.onload = () => {
        if (window.google?.accounts?.id) resolve(window.google.accounts.id)
        else script.onerror()
      }
      script.onerror = () => {
        script.remove()
        scriptPromise = null
        reject(new Error('Google 로그인 버튼을 불러오지 못했어요.'))
      }
      document.head.appendChild(script)
    })
  }
  return scriptPromise
}

export default function GoogleSignIn({ onSuccess }) {
  const { googleLogin, user } = useAuth()
  const button = useRef(null)
  const [status, setStatus] = useState('loading')
  const [error, setError] = useState('')
  const [attempt, setAttempt] = useState(0)
  const success = useRef(onSuccess)
  useEffect(() => { success.current = onSuccess }, [onSuccess])

  useEffect(() => {
    let active = true
    const host = button.current
    async function initialize() {
      setStatus('loading')
      setError('')
      try {
        const { clientId, nonce } = await api.googleConfig()
        if (!active) return
        if (!clientId) {
          setStatus('unconfigured')
          return
        }
        const identity = await googleIdentity()
        if (!active) return
        identity.initialize({
          client_id: clientId, nonce, auto_select: false,
          callback: async ({ credential }) => {
            if (!active) return
            setStatus('submitting')
            try {
              const account = await googleLogin(credential)
              if (active) success.current?.(account)
            } catch (requestError) {
              if (!active) return
              setError(requestError.message || 'Google 인증을 다시 진행해 주세요.')
              setStatus('error')
            }
          },
        })
        identity.renderButton(host, {
          type: 'standard',
          text: 'continue_with',
          theme: user ? 'outline' : 'filled_blue',
          shape: 'pill',
          size: 'large',
          logo_alignment: 'center',
          width: String(Math.min(400, Math.floor(host.clientWidth))),
          locale: 'ko',
        })
        setStatus('ready')
      } catch (requestError) {
        if (active) {
          setError(requestError.message || 'Google 로그인을 불러오지 못했어요.')
          setStatus('error')
        }
      }
    }
    initialize()
    return () => { active = false; host.replaceChildren() }
  }, [attempt, googleLogin, user])

  return (
    <div className="google-sign-in">
      <div ref={button} hidden={status !== 'ready' && status !== 'loading'} />
      {status === 'loading' && <p role="status">Google 로그인을 불러오는 중이에요.</p>}
      {status === 'submitting' && <p role="status">계정을 확인하고 있어요.</p>}
      {status === 'unconfigured' && <p className="field-help">Google 로그인을 준비 중이에요.</p>}
      {status === 'error' && <><p role="alert">{error}</p><button type="button" className="button button--secondary" onClick={() => setAttempt(attempt + 1)}>Google 로그인 다시 시도</button></>}
      {user && status === 'ready' && <p className="field-help">현재 계정에 Google 계정을 연결하면 저장한 문제를 그대로 이용할 수 있어요.</p>}
    </div>
  )
}
