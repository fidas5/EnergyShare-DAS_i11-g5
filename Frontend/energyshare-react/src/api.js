import Keycloak from 'keycloak-js'
import axios from 'axios'

const env = { ...import.meta.env, ...window.energyShareConfig }
const kc = new Keycloak({
  url: env.VITE_KEYCLOAK_URL,
  realm: env.VITE_KEYCLOAK_REALM,
  clientId: env.VITE_KEYCLOAK_CLIENT_ID,
})
const home = location.origin + '/'
export const session = { preview: true }
const options = { pkceMethod: 'S256', checkLoginIframe: false, redirectUri: home }
let initialized
function init() {
  return (initialized ??= kc.init({
    ...options,
    redirectUri: location.origin + location.pathname + location.search,
    onLoad: 'check-sso',
  }))
}
export async function login() {
  sessionStorage.setItem('connecting', 'yes')
  // Start from a fresh page so the adapter is initialized only once.
  location.assign(home)
}
export function logout() {
  sessionStorage.removeItem('connected')
  sessionStorage.removeItem('connecting')
  return kc.logout({ redirectUri: home })
}
export async function connect() {
  if (!sessionStorage.connected && !sessionStorage.connecting && !location.hash.includes('state='))
    return
  const requested = sessionStorage.connecting
  sessionStorage.removeItem('connecting')
  if (requested) {
    initialized = kc.init(options)
    await initialized
    await kc.login({ redirectUri: home })
    return
  }
  if (!(await init())) throw Error('Session terminée. Reconnectez-vous pour accéder à vos données.')
  const token = kc.tokenParsed
  const roles = token.realm_access?.roles || []
  const admin = roles.includes('ADMIN')
  const id = String(token.household_id ?? '').trim()
  Object.assign(session, {
    preview: false,
    admin,
    allowed: admin || roles.includes('USER'),
    id: !admin && /^[1-9]\d*$/.test(id) ? id : null,
    sub: token.sub,
    name: token.given_name || token.preferred_username || 'Membre',
    email: token.email,
    lastName: token.family_name,
  })
  sessionStorage.setItem('connected', 'yes')
}
const http = axios.create({
  baseURL: env.VITE_API_BASE_URL + '/api/',
  timeout: 20000,
  allowAbsoluteUrls: false,
})
http.interceptors.request.use(async (config) => {
  if (session.preview || !kc.authenticated) throw Error('Connectez-vous pour accéder à cette fonction.')
  try {
    await kc.updateToken(45)
  } catch {
    throw Error('Session expirée. Reconnectez-vous.')
  }
  config.headers.Authorization = 'Bearer ' + kc.token
  return config
})
export async function api(url, method = 'get', data, signal) {
  if (!url || url.startsWith('/') || url.includes('..') || url.includes(':'))
    throw Error('Chemin invalide')
  const result = await http.request({
    url,
    method,
    data,
    signal,
    timeout: url.startsWith('ai/') ? 120000 : 20000,
  })
  return result.data
}
export function explain(e) {
  const status = e.response?.status
  const messages = {
    401: 'Session invalide. Reconnectez-vous.',
    403: 'Accès refusé pour ce compte.',
    404: 'Ressource introuvable.',
    503: 'Service indisponible. Réessayez dans un instant.',
  }
  if (messages[status]) return messages[status]
  if (status >= 500) return 'Le service rencontre un problème. Réessayez plus tard.'
  const body = e.response?.data
  if (body?.errors && typeof body.errors === 'object') {
    return Object.entries(body.errors)
      .map(([field, error]) => field + ' — ' + error)
      .join(', ')
  }
  return String(
    body?.message ||
      body?.error ||
      (e.isAxiosError ? 'Connexion impossible. Vérifiez la Gateway et votre réseau.' : e.message),
  )
}
