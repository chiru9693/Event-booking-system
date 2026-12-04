
const RAW_BASE =
  import.meta.env?.VITE_API_BASE_URL ||
  'https://cohortseat-backend-7rlu.onrender.com';

const API_BASE = RAW_BASE.replace(/\/+$/, '');

const TOKEN_KEY = 'cohortseat_token';
const USER_KEY = 'cohortseat_user';

export function getStoredAuth() {
  const token = localStorage.getItem(TOKEN_KEY);
  const rawUser = localStorage.getItem(USER_KEY);
  if (!token || !rawUser) return null;

  try {
    return { token, user: JSON.parse(rawUser) };
  } catch {
    return null;
  }
}

export function setStoredAuth(auth) {
  localStorage.setItem(TOKEN_KEY, auth.token);
  localStorage.setItem(USER_KEY, JSON.stringify(auth.user));
}

export function clearStoredAuth() {
  localStorage.removeItem(TOKEN_KEY);
  localStorage.removeItem(USER_KEY);
}

async function request(path, { method = 'GET', body, token, headers = {} } = {}) {
  const url = `${API_BASE}${path}`;

  const reqHeaders = {
    'Content-Type': 'application/json',
    ...headers,
  };

  if (token) {
    reqHeaders.Authorization = `Bearer ${token}`;
  }

  const res = await fetch(url, {
    method,
    headers: reqHeaders,
    body: body !== undefined ? JSON.stringify(body) : undefined,
  });

  const text = await res.text();
  let data = null;

  try {
    data = text ? JSON.parse(text) : null;
  } catch {
    data = { message: text || 'Unexpected server response' };
  }

  if (!res.ok) {
    const err = new Error(data?.message || `Request failed (${res.status})`);
    err.status = res.status;
    err.code = data?.code || 'REQUEST_FAILED';
    throw err;
  }

  return data;
}

export const api = {
  register: (payload) =>
    request('/api/auth/register', { method: 'POST', body: payload }),

  login: (payload) =>
    request('/api/auth/login', { method: 'POST', body: payload }),

  // Forgot Password
  forgotPassword: (email) =>
    request('/api/auth/forgot-password', {
      method: 'POST',
      body: { email },
    }),

  // Reset Password
  resetPassword: (token, newPassword) =>
    request('/api/auth/reset-password', {
      method: 'POST',
      body: { token, newPassword },
    }),

  me: (token) => request('/api/auth/me', { token }),

  listEvents: (token) => request('/api/events', { token }),

  createEvent: (token, payload) =>
    request('/api/events', { method: 'POST', body: payload, token }),

  reconcileEvent: (token, eventId) =>
    request(`/api/events/${eventId}/reconcile`, { token }),

  placeHold: (token, eventId, seats) =>
    request(`/api/events/${eventId}/holds`, {
      method: 'POST',
      body: { seats },
      token,
    }),

  confirmHold: (token, holdId, idempotencyKey) =>
    request(`/api/holds/${holdId}/confirm`, {
      method: 'POST',
      token,
      headers: { 'Idempotency-Key': idempotencyKey },
      body: { idempotencyKey },
    }),

  cancelHold: (token, holdId) =>
    request(`/api/holds/${holdId}/cancel`, {
      method: 'POST',
      token,
    }),

  cancelBooking: (token, bookingId) =>
    request(`/api/bookings/${bookingId}/cancel`, {
      method: 'POST',
      token,
    }),

  myBookings: (token) => request('/api/my/bookings', { token }),
};
