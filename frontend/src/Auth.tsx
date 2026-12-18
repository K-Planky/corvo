import { useState } from 'react';
import { ApiError, login, register } from './api';
import type { User } from './types';

interface AuthProps {
  onAuthenticated: (user: User) => void;
  onCancel: () => void;
}

export default function Auth({ onAuthenticated, onCancel }: AuthProps) {
  const [mode, setMode] = useState<'login' | 'register'>('login');
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const registering = mode === 'register';

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    if (busy) return;
    if (registering && password !== confirmPassword) {
      setError('Passwords do not match.');
      return;
    }
    setBusy(true);
    setError(null);
    try {
      const auth = registering
        ? await register(username, password)
        : await login(username, password);
      onAuthenticated(auth.user);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not reach the server.');
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className="card auth">
      <img className="logo-mark" src="/crow.svg" alt="" width="72" height="72" />
      <h1 className="logo">Corvo</h1>
      <p className="tagline">Outsmart the crow.</p>

      <form onSubmit={submit}>
        <label>
          Username
          <input
            name="username"
            autoComplete="username"
            value={username}
            onChange={(e) => setUsername(e.target.value)}
            required
          />
        </label>

        <label>
          Password
          <input
            name="password"
            type="password"
            autoComplete={registering ? 'new-password' : 'current-password'}
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            required
          />
        </label>

        {registering && (
          <label>
            Confirm password
            <input
              name="confirmPassword"
              type="password"
              autoComplete="new-password"
              value={confirmPassword}
              onChange={(e) => setConfirmPassword(e.target.value)}
              required
            />
          </label>
        )}

        {error && <p className="error" role="alert">{error}</p>}

        <button type="submit" className="btn btn-primary" disabled={busy}>
          {busy ? 'Please wait…' : registering ? 'Create account' : 'Sign in'}
        </button>
      </form>

      <p className="switch">
        {registering ? 'Already have an account?' : 'New here?'}{' '}
        <button
          type="button"
          className="link"
          disabled={busy}
          onClick={() => {
            setMode(registering ? 'login' : 'register');
            setError(null);
            setConfirmPassword('');
          }}
        >
          {registering ? 'Sign in' : 'Create one'}
        </button>
      </p>
      <button type="button" className="link back-link" disabled={busy} onClick={onCancel}>
        ← Back to lobby
      </button>
    </section>
  );
}
