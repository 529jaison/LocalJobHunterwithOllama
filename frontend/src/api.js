const API_BASE = '/api/v1';

async function requestJson(url, options = {}) {
  const response = await fetch(`${API_BASE}${url}`, {
    headers: {
      'Content-Type': 'application/json',
      ...(options.headers || {})
    },
    ...options
  });

  if (!response.ok) {
    let message = `Request failed (${response.status})`;
    try {
      const err = await response.json();
      message = err.message || err.error || message;
    } catch {
      const text = await response.text().catch(() => '');
      if (text) message = text;
    }
    throw new Error(message);
  }

  if (response.status === 204) {
    return null;
  }
  return response.json();
}

export const api = {
  listJobs: (country) =>
    requestJson(country ? `/jobs?country=${encodeURIComponent(country)}` : '/jobs'),

  clearJobs: () =>
    requestJson('/jobs', {
      method: 'DELETE'
    }),

  searchJobs: ({ techStack, country, limit, minMatchScore = 80, sponsorshipOnly = true }) =>
    requestJson('/jobs/search', {
      method: 'POST',
      body: JSON.stringify({ techStack, country, limit, minMatchScore, sponsorshipOnly })
    }),

  importJob: (payload) =>
    requestJson('/jobs/import', {
      method: 'POST',
      body: JSON.stringify(payload)
    }),

  updateJob: (id, payload) =>
    requestJson(`/jobs/${id}`, {
      method: 'PATCH',
      body: JSON.stringify(payload)
    }),

  deleteJob: (id) =>
    requestJson(`/jobs/${id}`, {
      method: 'DELETE'
    }),

  getPortals: (country, techStackList) => {
    const params = new URLSearchParams({ country });
    (techStackList || []).forEach((kw) => params.append('techStack', kw));
    return requestJson(`/jobs/portals?${params.toString()}`);
  },

  getJob: (id) => requestJson(`/jobs/${id}`),

  getResumeStatus: () => requestJson('/jobs/resume-status'),

  getSearchStats: () => requestJson('/jobs/search-stats')
};
