import React, { useState } from 'react';
import { api } from '../api';

export default function CreateWorkshopForm({ token, onCreated }) {
  const [name, setName] = useState('');
  const [capacity, setCapacity] = useState(10);
  const [instructor, setInstructor] = useState('');
  const [location, setLocation] = useState('');
  const [scheduledAt, setScheduledAt] = useState('');
  const [description, setDescription] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  async function handleSubmit(e) {
    e.preventDefault();
    setError('');
    setLoading(true);
    try {
      const payload = {
        name,
        capacity: Number(capacity),
        instructor: instructor || null,
        location: location || null,
        description: description || null,
        scheduledAt: scheduledAt ? new Date(scheduledAt).toISOString() : null,
      };
      const created = await api.createEvent(token, payload);
      setName('');
      setCapacity(10);
      setInstructor('');
      setLocation('');
      setScheduledAt('');
      setDescription('');
      onCreated(created);
    } catch (err) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  }

  return (
    <div style={{ maxWidth: '600px' }}>
      <div className="section-header">
        <div>
          <h2>Host a Limited-Capacity Workshop</h2>
          <p className="muted" style={{ margin: '0.2rem 0 0' }}>
            Fixed seat capacity is enforced strictly at the database layer.
          </p>
        </div>
      </div>

      <div className="card">
        {error && <div className="alert alert-error">{error}</div>}

        <form onSubmit={handleSubmit}>
          <div className="form-group">
            <label htmlFor="ev-name">Workshop Name *</label>
            <input
              id="ev-name"
              type="text"
              required
              minLength={2}
              maxLength={200}
              placeholder="e.g. Postgres Locking & Concurrency Deep Dive"
              value={name}
              onChange={(e) => setName(e.target.value)}
            />
          </div>

          <div className="form-group">
            <label htmlFor="ev-cap">Fixed Seat Capacity *</label>
            <input
              id="ev-cap"
              type="number"
              required
              min={1}
              value={capacity}
              onChange={(e) => setCapacity(e.target.value)}
            />
          </div>

          <div className="form-group">
            <label htmlFor="ev-inst">Instructor</label>
            <input
              id="ev-inst"
              type="text"
              maxLength={120}
              placeholder="e.g. Martin Kleppmann"
              value={instructor}
              onChange={(e) => setInstructor(e.target.value)}
            />
          </div>

          <div className="form-group">
            <label htmlFor="ev-loc">Location / Track</label>
            <input
              id="ev-loc"
              type="text"
              maxLength={200}
              placeholder="e.g. Lab 2B / Zoom Room 4"
              value={location}
              onChange={(e) => setLocation(e.target.value)}
            />
          </div>

          <div className="form-group">
            <label htmlFor="ev-date">Scheduled Date & Time</label>
            <input
              id="ev-date"
              type="datetime-local"
              value={scheduledAt}
              onChange={(e) => setScheduledAt(e.target.value)}
            />
          </div>

          <div className="form-group">
            <label htmlFor="ev-desc">Description</label>
            <textarea
              id="ev-desc"
              rows={3}
              maxLength={2000}
              placeholder="Topics, prerequisites, and hands-on exercises..."
              value={description}
              onChange={(e) => setDescription(e.target.value)}
            />
          </div>

          <button type="submit" className="btn btn-primary" disabled={loading}>
            {loading ? 'Creating...' : 'Create Workshop'}
          </button>
        </form>
      </div>
    </div>
  );
}
