import { ref } from 'vue'

const TOKEN_KEY = 'hospital_token'

export const token = ref(localStorage.getItem(TOKEN_KEY) || '')
export const currentUser = ref(null)

export function setToken(value) {
  token.value = value || ''
  if (value) {
    localStorage.setItem(TOKEN_KEY, value)
  } else {
    localStorage.removeItem(TOKEN_KEY)
  }
}

export function clearToken() {
  setToken('')
  currentUser.value = null
}

export function requestLogin() {
  window.dispatchEvent(new Event('need-login'))
}

export function notifyAuthExpired() {
  clearToken()
  window.dispatchEvent(new Event('auth-expired'))
}
