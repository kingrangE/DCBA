export function problemPoolAfterAuth(state) {
  if (state?.settings === true) return { pathname: '/mypage', search: '' }
  const search = state?.poolSearch
  return {
    pathname: '/dashboard',
    search: typeof search === 'string' && search.startsWith('?') ? search : '',
  }
}
