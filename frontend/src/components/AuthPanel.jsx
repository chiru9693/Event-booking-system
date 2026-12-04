
import React, { useState } from 'react';
import { api } from '../api';

export default function AuthPanel({ onAuthenticated }) {
  const [mode, setMode] = useState(
    new URLSearchParams(window.location.search).has('resetToken')
      ? 'reset'
      : 'login'
  );

  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [resetToken] = useState(
    new URLSearchParams(window.location.search).get('resetToken') || ''
  );
  const [error, setError] = useState('');
  const [success, setSuccess] = useState('');
  const [loading, setLoading] = useState(false);

  async function handleSubmit(e) {
    e.preventDefault();
    setError('');
    setSuccess('');
    setLoading(true);

    try {
      if (mode === 'forgot') {
        const result = await api.forgotPassword(email);
        setSuccess(typeof result === 'string' ? result : result.message);
      } else if (mode === 'reset') {
        if (password !== confirmPassword) {
          throw new Error('Passwords do not match.');
        }

        const result = await api.resetPassword(resetToken, password);
        setSuccess(typeof result === 'string' ? result : result.message);
        window.history.replaceState({}, '', window.location.pathname);
        setMode('login');
        setPassword('');
        setConfirmPassword('');
      } else {
        const auth = mode === 'register'
          ? await api.register({ name, email, password })
          : await api.login({ email, password });

        onAuthenticated(auth);
      }
    } catch (err) {
      setError(err.message || 'Something went wrong.');
    } finally {
      setLoading(false);
    }
  }

  const changeMode = (nextMode) => {
    setMode(nextMode);
    setError('');
    setSuccess('');
  };

  return (
    <div className="auth-wrap">
      <div className="card">
        <div style={{ marginBottom: '1rem' }}>
          <div className="brand" style={{ marginBottom: '0.35rem' }}>
            <span>CohortSeat</span>
            <span className="brand-badge">Workshops</span>
          </div>
          <p className="muted" style={{ margin: 0 }}>
            Limited-capacity technical workshops with deterministic seat holds and idempotent booking confirmation.
          </p>
        </div>

        {mode === 'login' || mode === 'register' ? (
          <div className="auth-tabs">
            <button
              type="button"
              className={`auth-tab ${mode === 'login' ? 'active' : ''}`}
              onClick={() => changeMode('login')}
            >
              Log In
            </button>
            <button
              type="button"
              className={`auth-tab ${mode === 'register' ? 'active' : ''}`}
              onClick={() => changeMode('register')}
            >
              Sign Up
            </button>
          </div>
        ) : (
          <h3>
            {mode === 'forgot' ? 'Forgot Password' : 'Reset Password'}
          </h3>
        )}

        {error && <div className="alert alert-error">{error}</div>}
        {success && <div className="alert alert-success">{success}</div>}

        <form onSubmit={handleSubmit}>
          {mode === 'register' && (
            <div className="form-group">
              <label htmlFor="auth-name">Full Name</label>
              <input
                id="auth-name"
                type="text"
                required
                minLength={2}
                placeholder="Ada Lovelace"
                value={name}
                onChange={(e) => setName(e.target.value)}
              />
            </div>
          )}

          {mode !== 'reset' && (
            <div className="form-group">
              <label htmlFor="auth-email">Email</label>
              <input
                id="auth-email"
                type="email"
                required
                placeholder="ada@example.com"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
              />
            </div>
          )}

          {(mode === 'login' || mode === 'register' || mode === 'reset') && (
            <div className="form-group">
              <label htmlFor="auth-password">
                {mode === 'reset' ? 'New Password' : 'Password'}
              </label>
              <input
                id="auth-password"
                type="password"
                required
                minLength={6}
                placeholder="At least 6 characters"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
              />
            </div>
          )}

          {mode === 'reset' && (
            <div className="form-group">
              <label htmlFor="confirm-password">Confirm New Password</label>
              <input
                id="confirm-password"
                type="password"
                required
                minLength={6}
                placeholder="Re-enter new password"
                value={confirmPassword}
                onChange={(e) => setConfirmPassword(e.target.value)}
              />
            </div>
          )}

          <button
            type="submit"
            className="btn btn-primary"
            style={{ width: '100%' }}
            disabled={loading || (mode === 'reset' && !resetToken)}
          >
            {loading
              ? 'Please wait...'
              : mode === 'register'
                ? 'Create Account'
                : mode === 'forgot'
                  ? 'Send Reset Link'
                  : mode === 'reset'
                    ? 'Reset Password'
                    : 'Log In'}
          </button>
        </form>

        {mode === 'login' && (
          <p style={{ textAlign: 'center', marginTop: '1rem' }}>
            <button type="button" className="auth-tab"
              onClick={() => changeMode('forgot')}>
              Forgot Password?
            </button>
          </p>
        )}

        {mode === 'reset' && !resetToken && (
          <p className="alert alert-error">
            Reset token missing. Please request a new reset link.
          </p>
        )}

        {(mode === 'forgot' || mode === 'reset') && (
          <p style={{ textAlign: 'center', marginTop: '1rem' }}>
            <button type="button" className="auth-tab"
              onClick={() => changeMode('login')}>
              Back to Login
            </button>
          </p>
        )}
      </div>
    </div>
  );
}
