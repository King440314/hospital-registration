import http from './http'

export const login = (data) => http.post('/auth/login', data)
export const logout = () => http.post('/auth/logout')
export const getMe = () => http.get('/users/me')

export const getDepartments = () => http.get('/departments')
export const getSchedules = (params) => http.get('/schedules', { params })
export const getSchedule = (id) => http.get(`/schedules/${id}`)
export const getStock = (id) => http.get(`/schedules/${id}/stock`)

export const prepare = (scheduleId) => http.post('/registrations/prepare', { scheduleId })
export const createRegistration = (data) => http.post('/registrations', data)
export const payRegistration = (orderNo) =>
  http.post(`/registrations/${orderNo}/pay`, { payChannel: 'MOCK' })
export const cancelRegistration = (orderNo, reason = 'OTHER') =>
  http.post(`/registrations/${orderNo}/cancel`, { reason })
export const getRegistrations = (params) => http.get('/registrations', { params })
export const getRegistrationDetail = (orderNo) => http.get(`/registrations/${orderNo}`)
