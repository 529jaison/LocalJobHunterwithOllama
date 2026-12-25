import React, { useEffect, useMemo, useState } from 'react';
import {
  AlertTriangle,
  ArrowUpDown,
  Award,
  Briefcase,
  Building2,
  CheckCircle2,
  Copy,
  Download,
  Edit3,
  ExternalLink,
  FileCheck2,
  Globe2,
  IndianRupee,
  Loader2,
  Mail,
  MapPin,
  PlusCircle,
  Search,
  ShieldCheck,
  StickyNote,
  Trash2,
  X
} from 'lucide-react';
import { api } from '../api.js';

const ALLOWED_COUNTRIES = [
  { value: 'India', label: 'India' },
  { value: 'UAE', label: 'UAE (Dubai / Abu Dhabi)' },
  { value: 'Gulf', label: 'Gulf (GCC)' },
  { value: 'Oman', label: 'Oman' },
  { value: 'Muscat', label: 'Muscat (Oman)' },
  { value: 'Singapore', label: 'Singapore' },
  { value: 'Australia', label: 'Australia' },
  { value: 'New Zealand', label: 'New Zealand' }
];

const PORTAL_SOURCES = [
  'NAUKRI',
  'LINKEDIN',
  'INDEED_INDIA',
  'INSTAHYRE',
  'FOUNDIT',
  'APNA',
  'NAUKRIGULF',
  'BAYT',
  'GULFTALENT',
  'MYCAREERSFUTURE',
  'JOBSTREET',
  'SEEK',
  'TRADEME'
];

const JOB_STATUSES = ['SAVED', 'APPLIED', 'INTERVIEWING', 'OFFER', 'ARCHIVED'];

function csvEscape(value) {
  const str = String(value ?? '').replace(/\r?\n/g, ' ');
  return `"${str.replace(/"/g, '""')}"`;
}

export default function JobsWorkspace({ notify, resumeInfo, onOpenResumeModal }) {
  const [techInput, setTechInput] = useState('Java, Spring Boot, Microservices');
  const [country, setCountry] = useState('India');
  const [limit, setLimit] = useState(15);
  const [minMatchScore, setMinMatchScore] = useState(80);
  const [sponsorshipOnly, setSponsorshipOnly] = useState(true);

  const [jobs, setJobs] = useState([]);
  const [portals, setPortals] = useState([]);
  const [searchStats, setSearchStats] = useState(null);
  const [selectedJobId, setSelectedJobId] = useState(null);
  const [loadingJobs, setLoadingJobs] = useState(true);
  const [searching, setSearching] = useState(false);

  const [sidebarQuery, setSidebarQuery] = useState('');
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [onlySponsoredFilter, setOnlySponsoredFilter] = useState(false);
  const [onlyEmailFilter, setOnlyEmailFilter] = useState(false);
  const [sortBy, setSortBy] = useState('MATCH_DESC');

  const [showImport, setShowImport] = useState(false);
  const [importing, setImporting] = useState(false);
  const [importForm, setImportForm] = useState({
    title: '',
    company: '',
    source: 'NAUKRI',
    country: 'India',
    location: '',
    techStack: 'Java, Spring Boot',
    applyUrl: '',
    description: ''
  });

  const [editingJd, setEditingJd] = useState(false);
  const [jdDraft, setJdDraft] = useState('');
  const [savingJd, setSavingJd] = useState(false);

  const [notesDraft, setNotesDraft] = useState('');
  const [savingNotes, setSavingNotes] = useState(false);

  useEffect(() => {
    loadWorkspaceData();
  }, []);

  useEffect(() => {
    const keywords = techInput
      .split(',')
      .map((s) => s.trim())
      .filter(Boolean);
    api
      .getPortals(country, keywords)
      .then(setPortals)
      .catch(() => {});
  }, [country, techInput]);

  async function loadWorkspaceData() {
    setLoadingJobs(true);
    try {
      const [jobList, stats] = await Promise.all([
        api.listJobs().catch(() => []),
        api.getSearchStats().catch(() => null)
      ]);
      setJobs(jobList);
      if (stats) setSearchStats(stats);
      if (jobList.length === 0) {
        setSelectedJobId(null);
      } else if (!selectedJobId || !jobList.some((j) => j.id === selectedJobId)) {
        const inCountry = jobList.find((j) => (j.country || '').toLowerCase() === country.toLowerCase());
        setSelectedJobId(inCountry ? inCountry.id : null);
      }
    } catch (err) {
      notify('error', `Could not load jobs: ${err.message}`);
    } finally {
      setLoadingJobs(false);
    }
  }

  const filteredJobs = useMemo(() => {
    const q = sidebarQuery.trim().toLowerCase();
    const activeCountryLower = (country || '').trim().toLowerCase();

    const filtered = jobs.filter((job) => {
      if (activeCountryLower && (job.country || '').trim().toLowerCase() !== activeCountryLower) {
        return false;
      }
      const jobStatus = job.status || 'SAVED';
      if (statusFilter !== 'ALL' && jobStatus !== statusFilter) {
        return false;
      }
      if (onlySponsoredFilter && !job.sponsorshipAvailable) {
        return false;
      }
      if (onlyEmailFilter && !job.contactEmail) {
        return false;
      }
      if (!q) return true;
      const haystack = `${job.title} ${job.company} ${job.location || ''} ${job.country || ''} ${job.techStack || ''} ${job.matchedCriteria || ''}`.toLowerCase();
      return haystack.includes(q);
    });

    return [...filtered].sort((a, b) => {
      if (sortBy === 'SPONSOR_FIRST') {
        const spDiff = (b.sponsorshipAvailable ? 1 : 0) - (a.sponsorshipAvailable ? 1 : 0);
        if (spDiff !== 0) return spDiff;
      }
      if (sortBy === 'NEWEST') {
        return new Date(b.createdAt || 0) - new Date(a.createdAt || 0);
      }
      return (b.matchScore ?? 0) - (a.matchScore ?? 0);
    });
  }, [jobs, country, sidebarQuery, statusFilter, onlySponsoredFilter, onlyEmailFilter, sortBy]);

  const kpis = useMemo(() => {
    const scores = filteredJobs
      .map((j) => j.matchScore)
      .filter((s) => typeof s === 'number');
    const avgScore =
      scores.length > 0
        ? Math.round(scores.reduce((acc, s) => acc + s, 0) / scores.length)
        : null;
    const verifiedReachable = filteredJobs.filter((j) => j.sponsorshipAvailable || j.contactEmail).length;
    const activeCount = filteredJobs.filter(
      (j) => j.status === 'APPLIED' || j.status === 'INTERVIEWING' || j.status === 'OFFER'
    ).length;
    return {
      totalJobs: filteredJobs.length,
      avgScore,
      verifiedReachable,
      activeCount
    };
  }, [filteredJobs]);

  const selectedJob = useMemo(
    () => filteredJobs.find((j) => j.id === selectedJobId) || null,
    [filteredJobs, selectedJobId]
  );

  useEffect(() => {
    setNotesDraft(selectedJob?.notes || '');
  }, [selectedJob?.id]);

  // Arrow up/down keyboard navigation inside job list
  useEffect(() => {
    function handleKeyDown(e) {
      if (e.target.tagName === 'INPUT' || e.target.tagName === 'TEXTAREA' || e.target.tagName === 'SELECT') {
        return;
      }
      if (filteredJobs.length === 0) return;
      if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
        e.preventDefault();
        const idx = filteredJobs.findIndex((j) => j.id === selectedJobId);
        const nextIdx =
          e.key === 'ArrowDown'
            ? Math.min(filteredJobs.length - 1, idx + 1)
            : Math.max(0, idx <= 0 ? 0 : idx - 1);
        setSelectedJobId(filteredJobs[nextIdx].id);
        setEditingJd(false);
      }
    }
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [filteredJobs, selectedJobId]);

  async function handleSearch(e) {
    e.preventDefault();
    const techStack = techInput
      .split(',')
      .map((s) => s.trim())
      .filter(Boolean);
    if (techStack.length === 0) {
      notify('error', 'Enter at least one technical keyword.');
      return;
    }

    setSearching(true);
    try {
      const results = await api.searchJobs({
        techStack,
        country,
        limit: Number(limit) || 15,
        minMatchScore: Number(minMatchScore),
        sponsorshipOnly
      });
      const stats = await api.getSearchStats().catch(() => null);
      setSearchStats(stats);
      setJobs(results);
      setStatusFilter('ALL');
      setOnlySponsoredFilter(false);
      setOnlyEmailFilter(false);
      setSidebarQuery('');
      setEditingJd(false);
      if (results.length > 0) {
        setSelectedJobId(results[0].id);
        notify(
          'success',
          `Found ${results.length} unique job(s) in ${country} matching >= ${minMatchScore}%${country !== 'India' ? (sponsorshipOnly ? ' with visa sponsorship' : ' with sponsorship or HR email') : ''}.`
        );
      } else {
        setSelectedJobId(null);
        notify(
          'info',
          `No live jobs found in ${country} matching >= ${minMatchScore}%${country !== 'India' ? (sponsorshipOnly ? ' with visa sponsorship' : ' with sponsorship or HR email') : ''}. List kept empty.`
        );
      }
    } catch (err) {
      notify('error', `Job search failed: ${err.message}`);
    } finally {
      setSearching(false);
    }
  }

  async function handleImportJob(e) {
    e.preventDefault();
    setImporting(true);
    try {
      const saved = await api.importJob(importForm);
      setCountry(saved.country || importForm.country);
      await loadWorkspaceData();
      setSelectedJobId(saved.id);
      setShowImport(false);
      setImportForm((prev) => ({
        ...prev,
        title: '',
        company: '',
        applyUrl: '',
        description: ''
      }));
      notify('success', `Imported "${saved.title}" from ${saved.source} (${saved.matchScore ?? '—'}% match).`);
    } catch (err) {
      notify('error', `Import failed: ${err.message}`);
    } finally {
      setImporting(false);
    }
  }

  async function handleStatusChange(newStatus) {
    if (!selectedJob) return;
    try {
      const updated = await api.updateJob(selectedJob.id, { status: newStatus });
      setJobs((prev) => prev.map((j) => (j.id === updated.id ? updated : j)));
      notify('success', `Marked job as ${newStatus}.`);
    } catch (err) {
      notify('error', `Status update failed: ${err.message}`);
    }
  }

  async function handleSaveNotes() {
    if (!selectedJob) return;
    setSavingNotes(true);
    try {
      const updated = await api.updateJob(selectedJob.id, { notes: notesDraft });
      setJobs((prev) => prev.map((j) => (j.id === updated.id ? updated : j)));
      notify('success', 'Saved application notes.');
    } catch (err) {
      notify('error', `Could not save notes: ${err.message}`);
    } finally {
      setSavingNotes(false);
    }
  }

  async function handleSaveJd() {
    if (!selectedJob || !jdDraft.trim()) return;
    setSavingJd(true);
    try {
      const updated = await api.updateJob(selectedJob.id, { description: jdDraft.trim() });
      setJobs((prev) => prev.map((j) => (j.id === updated.id ? updated : j)));
      setEditingJd(false);
      notify('success', `Updated JD and recalculated resume match (${updated.matchScore ?? '—'}%).`);
    } catch (err) {
      notify('error', `Failed to update job description: ${err.message}`);
    } finally {
      setSavingJd(false);
    }
  }

  async function handleDeleteJob() {
    if (!selectedJob) return;
    try {
      await api.deleteJob(selectedJob.id);
      const remaining = jobs.filter((j) => j.id !== selectedJob.id);
      setJobs(remaining);
      const remainingInCountry = remaining.filter(
        (j) => (j.country || '').toLowerCase() === country.toLowerCase()
      );
      setSelectedJobId(remainingInCountry.length > 0 ? remainingInCountry[0].id : null);
      notify('success', `Removed "${selectedJob.title}".`);
    } catch (err) {
      notify('error', `Delete failed: ${err.message}`);
    }
  }

  async function handleClearAllJobs() {
    try {
      await api.clearJobs();
      setJobs([]);
      setSearchStats(null);
      setSelectedJobId(null);
      notify('info', 'Cleared live job results.');
    } catch (err) {
      notify('error', `Clear failed: ${err.message}`);
    }
  }

  function handleExportCsv() {
    if (filteredJobs.length === 0) {
      notify('info', 'No jobs to export.');
      return;
    }
    const headers = [
      'Title',
      'Company',
      'Location',
      'Country',
      'Source',
      'Match Score (%)',
      'Visa Sponsorship',
      'HR Email',
      'Salary',
      'Status',
      'Matched Criteria',
      'Missing Criteria',
      'Notes',
      'Apply URL'
    ];
    const rows = filteredJobs.map((j) => [
      csvEscape(j.title),
      csvEscape(j.company),
      csvEscape(j.location),
      csvEscape(j.country),
      csvEscape(j.source),
      csvEscape(j.matchScore ?? ''),
      csvEscape(j.sponsorshipAvailable ? 'Yes' : 'No'),
      csvEscape(j.contactEmail || ''),
      csvEscape(j.salaryRange || ''),
      csvEscape(j.status || 'SAVED'),
      csvEscape(j.matchedCriteria || ''),
      csvEscape(j.missingCriteria || ''),
      csvEscape(j.notes || ''),
      csvEscape(j.applyUrl)
    ].join(','));
    const csv = [headers.join(','), ...rows].join('\n');
    const blob = new Blob([csv], { type: 'text/csv;charset=utf-8;' });
    const url = window.URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `jobhunt-${country.toLowerCase().replace(/\s+/g, '-')}-matches.csv`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    window.URL.revokeObjectURL(url);
    notify('success', `Exported ${filteredJobs.length} job(s) to CSV.`);
  }

  async function copyToClipboard(text, label) {
    try {
      await navigator.clipboard.writeText(text);
      notify('success', `Copied ${label}.`);
    } catch {
      notify('error', 'Clipboard copy was blocked by browser.');
    }
  }

  const matchedSkillList = selectedJob?.matchedCriteria
    ? selectedJob.matchedCriteria.split(',').map((s) => s.trim()).filter(Boolean)
    : [];
  const missingSkillList = selectedJob?.missingCriteria
    ? selectedJob.missingCriteria.split(',').map((s) => s.trim()).filter(Boolean)
    : [];

  return (
    <div>
      {/* KPI Overview Strip */}
      <div className="kpi-strip">
        <div className="kpi-card">
          <div>
            <div className="kpi-label">Live Jobs ({country})</div>
            <div className="kpi-value">{kpis.totalJobs}</div>
            <div className="kpi-sub">Unique results · clears on launch</div>
          </div>
          <div className="kpi-icon">
            <Briefcase size={18} />
          </div>
        </div>

        <button
          type="button"
          className="kpi-card kpi-card-button"
          onClick={onOpenResumeModal}
          title="Click to inspect detected skills from your resume"
        >
          <div style={{ textAlign: 'left' }}>
            <div className="kpi-label">Avg Resume Fit</div>
            <div className="kpi-value">{kpis.avgScore !== null ? `${kpis.avgScore}%` : '—'}</div>
            <div className="kpi-sub">
              {resumeInfo?.fileName ? resumeInfo.fileName : 'Resume_Updated'}
            </div>
          </div>
          <div className="kpi-icon emerald">
            <Award size={18} />
          </div>
        </button>

        <div className="kpi-card">
          <div>
            <div className="kpi-label">Visa / HR Verified</div>
            <div className="kpi-value">{kpis.verifiedReachable}</div>
            <div className="kpi-sub">Sponsorship or direct HR email</div>
          </div>
          <div className="kpi-icon emerald">
            <ShieldCheck size={18} />
          </div>
        </div>

        <div className="kpi-card">
          <div>
            <div className="kpi-label">Active Pipeline</div>
            <div className="kpi-value">{kpis.activeCount}</div>
            <div className="kpi-sub">Applied / Interviewing / Offer</div>
          </div>
          <div className="kpi-icon">
            <CheckCircle2 size={18} />
          </div>
        </div>
      </div>

      {/* Missing Resume Warning */}
      {resumeInfo && !resumeInfo.loaded && (
        <div className="setup-banner">
          <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
            <AlertTriangle size={16} />
            <span>
              Resume file not found in <code>{resumeInfo.directory}</code>. Place your latest <code>.docx</code> or <code>.pdf</code> resume there for &gt;=80% job matching.
            </span>
          </div>
        </div>
      )}

      {/* Search Bar */}
      <form className="card search-bar" onSubmit={handleSearch}>
        <div className="field">
          <label className="field-label" htmlFor="techStack">
            Technical Stack Keywords
          </label>
          <input
            id="techStack"
            className="input"
            value={techInput}
            onChange={(e) => setTechInput(e.target.value)}
            placeholder="Java, Spring Boot, Microservices, Kafka"
          />
        </div>

        <div className="field">
          <label className="field-label" htmlFor="country">
            Target Country
          </label>
          <select
            id="country"
            className="select"
            value={country}
            onChange={(e) => {
              const next = e.target.value;
              setCountry(next);
              setImportForm((f) => ({ ...f, country: next }));
            }}
          >
            {ALLOWED_COUNTRIES.map((c) => (
              <option key={c.value} value={c.value}>
                {c.label}
              </option>
            ))}
          </select>
        </div>

        <div className="field">
          <label className="field-label" htmlFor="limit">
            Max Results
          </label>
          <select
            id="limit"
            className="select"
            value={limit}
            onChange={(e) => setLimit(Number(e.target.value))}
          >
            <option value={10}>10 jobs</option>
            <option value={15}>15 jobs</option>
            <option value={25}>25 jobs</option>
            <option value={50}>50 jobs</option>
          </select>
        </div>

        <div className="field">
          <label className="field-label" htmlFor="minMatch">
            Resume Match Gate
          </label>
          <select
            id="minMatch"
            className="select"
            value={minMatchScore}
            onChange={(e) => setMinMatchScore(Number(e.target.value))}
          >
            <option value={80}>80%+ (Recommended)</option>
            <option value={85}>85%+ (High Fit)</option>
            <option value={90}>90%+ (Exact Fit)</option>
            <option value={70}>70%+ (Broader)</option>
          </select>
        </div>

        <div className="field">
          <label className="field-label" htmlFor="visaFilter">
            Outside-India Visa Filter
          </label>
          <select
            id="visaFilter"
            className="select"
            value={sponsorshipOnly ? 'SPONSORSHIP_ONLY' : 'SPONSORSHIP_OR_EMAIL'}
            onChange={(e) => setSponsorshipOnly(e.target.value === 'SPONSORSHIP_ONLY')}
            disabled={country === 'India'}
            title={country === 'India' ? 'Not needed for India jobs' : 'Filter outside-India jobs by visa sponsorship'}
          >
            <option value="SPONSORSHIP_ONLY">Visa Sponsorship Only</option>
            <option value="SPONSORSHIP_OR_EMAIL">Sponsorship or HR Email</option>
          </select>
        </div>

        <div style={{ display: 'flex', gap: '8px' }}>
          <button type="submit" className="btn btn-primary" disabled={searching}>
            {searching ? <Loader2 size={16} className="spin" /> : <Search size={16} />}
            {searching ? 'Searching...' : 'Search Jobs'}
          </button>
          <button
            type="button"
            className="btn btn-soft"
            onClick={() => setShowImport((s) => !s)}
            title="Import a job posting URL or full JD from regional portals"
          >
            <PlusCircle size={16} /> Import
          </button>
        </div>
      </form>

      {/* Search Funnel Summary */}
      {searchStats && searchStats.country?.toLowerCase() === country.toLowerCase() && (
        <div className="search-funnel">
          <span className="funnel-title">
            Last Search ({searchStats.country} · {(searchStats.durationMs / 1000).toFixed(1)}s):
          </span>
          <span className="badge">{searchStats.uniqueEvaluated} unique JDs scanned</span>
          <span className="badge badge-amber">{searchStats.rejectedBelowScore} below {searchStats.minMatchScore}% fit</span>
          {searchStats.country !== 'India' && (
            <span className="badge badge-rose">
              {searchStats.rejectedOutsideIndia} skipped ({searchStats.sponsorshipOnly ? 'no visa sponsorship' : 'no sponsorship / HR email'})
            </span>
          )}
          <span className="badge badge-emerald">{searchStats.qualified} listed</span>
        </div>
      )}

      {/* Regional Job Portal Launcher */}
      {portals.length > 0 && (
        <div className="card portal-bar">
          <div style={{ display: 'flex', alignItems: 'center', gap: '8px', fontSize: '13px', fontWeight: 600, color: '#334155' }}>
            <Globe2 size={16} color="#0d9488" />
            <span>Direct Portal Search for {country}:</span>
          </div>
          <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap' }}>
            {portals.map((portal) => (
              <a
                key={portal.name}
                href={portal.url}
                target="_blank"
                rel="noreferrer"
                title={portal.note}
                className="btn btn-secondary btn-sm"
                style={{ textDecoration: 'none' }}
              >
                {portal.name} <ExternalLink size={12} />
              </a>
            ))}
          </div>
        </div>
      )}

      {/* Import Job Card */}
      {showImport && (
        <form className="card" style={{ marginBottom: '18px' }} onSubmit={handleImportJob}>
          <div className="card-header">
            <h2 className="card-title">
              <PlusCircle size={16} color="#0d9488" /> Import Job from Regional Portal
            </h2>
            <button type="button" className="btn btn-secondary btn-sm" onClick={() => setShowImport(false)}>
              <X size={14} /> Close
            </button>
          </div>
          <div className="card-body" style={{ display: 'flex', flexDirection: 'column', gap: '12px' }}>
            <div style={{ display: 'grid', gridTemplateColumns: '1.3fr 1fr 0.8fr 0.8fr', gap: '12px' }}>
              <div className="field">
                <label className="field-label">Job Title *</label>
                <input
                  className="input"
                  required
                  value={importForm.title}
                  onChange={(e) => setImportForm({ ...importForm, title: e.target.value })}
                  placeholder="Senior Java Spring Boot Developer"
                />
              </div>
              <div className="field">
                <label className="field-label">Company *</label>
                <input
                  className="input"
                  required
                  value={importForm.company}
                  onChange={(e) => setImportForm({ ...importForm, company: e.target.value })}
                  placeholder="Company Name"
                />
              </div>
              <div className="field">
                <label className="field-label">Portal Source *</label>
                <select
                  className="select"
                  value={importForm.source}
                  onChange={(e) => setImportForm({ ...importForm, source: e.target.value })}
                >
                  {PORTAL_SOURCES.map((src) => (
                    <option key={src} value={src}>
                      {src}
                    </option>
                  ))}
                </select>
              </div>
              <div className="field">
                <label className="field-label">Country *</label>
                <select
                  className="select"
                  value={importForm.country}
                  onChange={(e) => setImportForm({ ...importForm, country: e.target.value })}
                >
                  {ALLOWED_COUNTRIES.map((c) => (
                    <option key={c.value} value={c.value}>
                      {c.label}
                    </option>
                  ))}
                </select>
              </div>
            </div>

            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr 1.5fr', gap: '12px' }}>
              <div className="field">
                <label className="field-label">City / Location</label>
                <input
                  className="input"
                  value={importForm.location}
                  onChange={(e) => setImportForm({ ...importForm, location: e.target.value })}
                  placeholder="Bengaluru / Dubai / Muscat / Singapore"
                />
              </div>
              <div className="field">
                <label className="field-label">Tech Stack</label>
                <input
                  className="input"
                  value={importForm.techStack}
                  onChange={(e) => setImportForm({ ...importForm, techStack: e.target.value })}
                  placeholder="Java 17, Spring Boot, Microservices"
                />
              </div>
              <div className="field">
                <label className="field-label">Job Posting / Apply URL *</label>
                <input
                  className="input"
                  required
                  value={importForm.applyUrl}
                  onChange={(e) => setImportForm({ ...importForm, applyUrl: e.target.value })}
                  placeholder="https://www.naukri.com/job-listings-..."
                />
              </div>
            </div>

            <div className="field">
              <label className="field-label">Job Description (full text recommended for accurate scoring)</label>
              <textarea
                className="textarea"
                rows={5}
                value={importForm.description}
                onChange={(e) => setImportForm({ ...importForm, description: e.target.value })}
                placeholder="Paste the job responsibilities and required skills here..."
              />
            </div>

            <div style={{ display: 'flex', justifyContent: 'flex-end' }}>
              <button type="submit" className="btn btn-primary" disabled={importing}>
                {importing ? <Loader2 size={15} className="spin" /> : <PlusCircle size={15} />}
                {importing ? 'Importing...' : 'Save Imported Job'}
              </button>
            </div>
          </div>
        </form>
      )}

      {/* Results Toolbar */}
      <div className="toolbar-row">
        <div style={{ display: 'flex', alignItems: 'center', gap: '8px', flexWrap: 'wrap' }}>
          <button
            type="button"
            className={`chip-toggle ${onlySponsoredFilter ? 'active' : ''}`}
            onClick={() => setOnlySponsoredFilter((v) => !v)}
          >
            <ShieldCheck size={13} /> Visa Sponsored Only
          </button>
          <button
            type="button"
            className={`chip-toggle ${onlyEmailFilter ? 'active' : ''}`}
            onClick={() => setOnlyEmailFilter((v) => !v)}
          >
            <Mail size={13} /> Direct HR Email
          </button>
        </div>

        <div style={{ display: 'flex', alignItems: 'center', gap: '8px', flexWrap: 'wrap' }}>
          <span style={{ fontSize: '12px', color: '#64748b', display: 'inline-flex', alignItems: 'center', gap: '4px' }}>
            <ArrowUpDown size={13} /> Sort:
          </span>
          <select
            className="select"
            style={{ width: 'auto', padding: '5px 10px', fontSize: '12.5px' }}
            value={sortBy}
            onChange={(e) => setSortBy(e.target.value)}
            aria-label="Sort job results"
          >
            <option value="MATCH_DESC">Highest Match %</option>
            <option value="SPONSOR_FIRST">Visa Sponsored First</option>
            <option value="NEWEST">Newest Found</option>
          </select>
          <button
            type="button"
            className="btn btn-secondary btn-sm"
            disabled={filteredJobs.length === 0}
            onClick={handleExportCsv}
          >
            <Download size={13} /> Export CSV
          </button>
        </div>
      </div>

      {/* Main Split Grid */}
      <div className="split-grid">
        {/* Left: Live Job Feed */}
        <div className="card">
          <div className="card-header">
            <h2 className="card-title">
              <Briefcase size={16} />
              Live Jobs ({country})
              <span className="badge badge-blue">{filteredJobs.length}</span>
            </h2>
            <div style={{ display: 'flex', gap: '6px' }}>
              <button type="button" className="btn btn-secondary btn-sm" onClick={loadWorkspaceData}>
                Refresh
              </button>
              {jobs.length > 0 && (
                <button type="button" className="btn btn-secondary btn-sm" onClick={handleClearAllJobs}>
                  Clear
                </button>
              )}
            </div>
          </div>

          <div className="sidebar-filters">
            <input
              className="input"
              style={{ padding: '7px 10px', fontSize: '12.5px' }}
              value={sidebarQuery}
              onChange={(e) => setSidebarQuery(e.target.value)}
              placeholder="Filter by title, company, city, or skill..."
            />
            <div className="filter-chips">
              {['ALL', ...JOB_STATUSES].map((st) => (
                <button
                  key={st}
                  type="button"
                  className={`filter-chip ${statusFilter === st ? 'active' : ''}`}
                  onClick={() => setStatusFilter(st)}
                >
                  {st}
                </button>
              ))}
            </div>
          </div>

          <div className="job-list">
            {loadingJobs ? (
              <div className="empty-state">
                <Loader2 size={24} className="spin" />
                <p>Checking live workspace...</p>
              </div>
            ) : filteredJobs.length === 0 ? (
              <div className="empty-state">
                <Briefcase size={28} />
                <h3>No matching jobs in {country}</h3>
                <p>Click <strong>Search Jobs</strong> to fetch unique live openings matching &gt;={minMatchScore}% of your resume{country !== 'India' ? (sponsorshipOnly ? ' with visa sponsorship' : ' with sponsorship or HR email') : ''}.</p>
              </div>
            ) : (
              filteredJobs.map((job) => (
                <button
                  type="button"
                  key={job.id}
                  className={`job-item ${job.id === selectedJobId ? 'selected' : ''}`}
                  onClick={() => {
                    setSelectedJobId(job.id);
                    setEditingJd(false);
                  }}
                >
                  <div className="job-item-title">{job.title}</div>
                  <div className="job-item-meta">
                    <span>{job.company}</span>
                    <span>•</span>
                    <span>{job.location || job.country}</span>
                  </div>
                  <div className="badges-row">
                    <span className="badge badge-blue">{job.source}</span>
                    <span className="badge">{job.status || 'SAVED'}</span>
                    {job.matchScore != null && (
                      <span className={`badge ${job.matchScore >= 85 ? 'badge-emerald' : job.matchScore >= 80 ? 'badge-teal' : 'badge-amber'}`}>
                        {job.matchScore}% Match
                      </span>
                    )}
                    {job.salaryRange && (
                      <span className="badge badge-emerald" title="Estimated Salary">
                        {job.salaryRange}
                      </span>
                    )}
                    {job.sponsorshipAvailable && (
                      <span className="badge badge-teal">
                        <ShieldCheck size={11} /> Visa Sponsorship
                      </span>
                    )}
                    {job.contactEmail && (
                      <span className="badge badge-blue" title={job.contactEmail}>
                        <Mail size={11} /> HR Email
                      </span>
                    )}
                  </div>
                </button>
              ))
            )}
          </div>
        </div>

        {/* Right: Job Detail */}
        <div className="card">
          {!selectedJob ? (
            <div className="empty-state">
              <FileCheck2 size={32} />
              <h3>Select a job posting</h3>
              <p>Run <strong>Search Jobs</strong> for a target country and pick any listing (or use Up/Down arrows) to inspect matched skills, missing gaps, visa sponsorship, HR email, and full JD.</p>
            </div>
          ) : (
            <div className="card-body">
              <div className="detail-header">
                <div>
                  <h2 className="detail-title">{selectedJob.title}</h2>
                  <div className="detail-submeta">
                    <span className="submeta-item">
                      <Building2 size={14} /> {selectedJob.company}
                    </span>
                    <span className="submeta-item">
                      <MapPin size={14} /> {selectedJob.location || selectedJob.country}
                    </span>
                    <span className="badge badge-blue">{selectedJob.source}</span>
                    {selectedJob.matchScore != null && (
                      <span className={`badge ${selectedJob.matchScore >= 85 ? 'badge-emerald' : selectedJob.matchScore >= 80 ? 'badge-teal' : 'badge-amber'}`}>
                        {selectedJob.matchScore}% Resume Fit
                      </span>
                    )}
                    {selectedJob.salaryRange && (
                      <span className="badge badge-emerald">
                        <IndianRupee size={11} /> {selectedJob.salaryRange}
                      </span>
                    )}
                    {selectedJob.sponsorshipAvailable && (
                      <span className="badge badge-teal">
                        <ShieldCheck size={12} /> Visa Sponsorship
                      </span>
                    )}
                    {selectedJob.contactEmail && (
                      <span style={{ display: 'inline-flex', alignItems: 'center', gap: '4px' }}>
                        <a
                          href={`mailto:${selectedJob.contactEmail.split(',')[0].trim()}`}
                          className="badge badge-blue"
                          style={{ textDecoration: 'none' }}
                          title="Send email directly to HR / Company contact"
                        >
                          <Mail size={12} /> {selectedJob.contactEmail}
                        </a>
                        <button
                          type="button"
                          className="btn btn-secondary btn-sm"
                          style={{ padding: '2px 6px' }}
                          onClick={() => copyToClipboard(selectedJob.contactEmail, 'HR email')}
                          title="Copy email address"
                        >
                          <Copy size={11} />
                        </button>
                      </span>
                    )}
                    <select
                      className="select"
                      style={{ width: 'auto', padding: '4px 8px', fontSize: '12px' }}
                      value={selectedJob.status || 'SAVED'}
                      onChange={(e) => handleStatusChange(e.target.value)}
                      title="Application tracker status"
                    >
                      {JOB_STATUSES.map((st) => (
                        <option key={st} value={st}>
                          {st}
                        </option>
                      ))}
                    </select>
                  </div>
                </div>

                <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap' }}>
                  <button
                    type="button"
                    className="btn btn-secondary btn-sm"
                    onClick={() => copyToClipboard(selectedJob.applyUrl, 'apply URL')}
                    title="Copy job URL"
                  >
                    <Copy size={13} /> Copy Link
                  </button>
                  <a
                    href={selectedJob.applyUrl}
                    target="_blank"
                    rel="noreferrer"
                    className="btn btn-primary btn-sm"
                    style={{ textDecoration: 'none' }}
                  >
                    <ExternalLink size={14} /> Apply Now
                  </a>
                  <button
                    type="button"
                    className="btn btn-danger-ghost btn-sm"
                    onClick={handleDeleteJob}
                    title="Delete this job posting"
                  >
                    <Trash2 size={14} />
                  </button>
                </div>
              </div>

              {/* Resume Criteria & Skill Gap Breakdown */}
              {(matchedSkillList.length > 0 || missingSkillList.length > 0) && (
                <div className={missingSkillList.length > 0 ? 'criteria-grid' : ''} style={{ marginTop: '16px', marginBottom: '14px' }}>
                  {matchedSkillList.length > 0 && (
                    <div className="criteria-box matched">
                      <div className="criteria-heading matched">
                        Matched Resume Criteria ({selectedJob.matchScore ?? '—'}%)
                      </div>
                      <div className="badges-row">
                        {matchedSkillList.map((skill, idx) => (
                          <span key={idx} className="badge badge-emerald">
                            {skill}
                          </span>
                        ))}
                      </div>
                    </div>
                  )}
                  {missingSkillList.length > 0 && (
                    <div className="criteria-box missing">
                      <div className="criteria-heading missing">
                        Missing / Gap Skills in JD ({missingSkillList.length})
                      </div>
                      <div className="badges-row">
                        {missingSkillList.map((skill, idx) => (
                          <span key={idx} className="badge badge-amber">
                            {skill}
                          </span>
                        ))}
                      </div>
                    </div>
                  )}
                </div>
              )}

              {/* Application Notes */}
              <div className="notes-box">
                <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: '6px' }}>
                  <span style={{ fontSize: '12px', fontWeight: 600, color: '#334155', display: 'inline-flex', alignItems: 'center', gap: '5px' }}>
                    <StickyNote size={13} color="#0d9488" /> Application Notes
                  </span>
                  <button
                    type="button"
                    className="btn btn-secondary btn-sm"
                    disabled={savingNotes || notesDraft === (selectedJob.notes || '')}
                    onClick={handleSaveNotes}
                  >
                    {savingNotes ? <Loader2 size={12} className="spin" /> : null}
                    Save Note
                  </button>
                </div>
                <input
                  className="input"
                  style={{ padding: '7px 10px', fontSize: '12.5px' }}
                  value={notesDraft}
                  onChange={(e) => setNotesDraft(e.target.value)}
                  placeholder="Add follow-up reminder, recruiter contact note, or interview date..."
                />
              </div>

              {selectedJob.description && selectedJob.description.length < 380 && (
                <div className="setup-banner" style={{ marginTop: '12px', marginBottom: '12px' }}>
                  <span>
                    Short summary detected ({selectedJob.description.length} chars). Open <strong>Apply Now</strong> and paste the full JD if needed for sharper scoring.
                  </span>
                  <button
                    type="button"
                    className="btn btn-secondary btn-sm"
                    onClick={() => {
                      setJdDraft(selectedJob.description || '');
                      setEditingJd(true);
                    }}
                  >
                    <Edit3 size={13} /> Paste Full JD
                  </button>
                </div>
              )}

              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginTop: '14px', marginBottom: '10px', gap: '8px', flexWrap: 'wrap' }}>
                <div className="badges-row">
                  {selectedJob.techStack &&
                    selectedJob.techStack
                      .split(',')
                      .map((tag) => tag.trim())
                      .filter(Boolean)
                      .slice(0, 12)
                      .map((tag, idx) => (
                        <span key={idx} className="badge">
                          {tag}
                        </span>
                      ))}
                </div>
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  onClick={() => {
                    setJdDraft(selectedJob.description || '');
                    setEditingJd((e) => !e);
                  }}
                >
                  <Edit3 size={13} /> {editingJd ? 'Cancel Edit' : 'Edit JD'}
                </button>
              </div>

              {editingJd ? (
                <div style={{ display: 'flex', flexDirection: 'column', gap: '10px' }}>
                  <textarea
                    className="textarea"
                    rows={14}
                    value={jdDraft}
                    onChange={(e) => setJdDraft(e.target.value)}
                  />
                  <div style={{ display: 'flex', justifyContent: 'flex-end' }}>
                    <button
                      type="button"
                      className="btn btn-primary btn-sm"
                      disabled={savingJd}
                      onClick={handleSaveJd}
                    >
                      {savingJd ? <Loader2 size={14} className="spin" /> : null}
                      Save &amp; Recalculate Score
                    </button>
                  </div>
                </div>
              ) : (
                <div className="jd-reader">
                  {selectedJob.description}
                </div>
              )}
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
