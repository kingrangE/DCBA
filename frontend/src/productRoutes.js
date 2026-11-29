export const practicePath = '/practice/order-api-latency'

export function problemPoolAfterAuth(state) {
  const search = state?.poolSearch
  return {
    pathname: '/dashboard',
    search: typeof search === 'string' && search.startsWith('?') ? search : '',
  }
}
