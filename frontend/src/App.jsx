import React, { useCallback, useEffect, useState } from 'react';
import {
  Briefcase,
  CheckCircle2,
  FileCheck2,
  FolderOpen,
  RefreshCw,
  SearchCheck,
  X,
  XCircle
} from 'lucide-react';
import { api } from './api.js';
import JobsWorkspace from './components/JobsWorkspace.jsx';

export default function App() {
  const [gatewayStatus, setGatewayStatus] = useState('checking');
  const [resumeInfo, setResumeInfo] = useState(null);
  const [showStatusPopover, setShowStatusPopover] = useState(false);
  const [showResumeModal, setShowResumeModal] = useState(false);
  const [toasts, setToasts] = useState([]);

  const notify = useCallback((type, message) => {
    const id = `${Date.now()}-${Math.random()}`;
    setToasts((prev) => [...prev, { id, type, message }]);
    setTimeout(() => {
      setToasts((prev) => prev.filter((t) => t.id !== id));
    }, 5000);
  }, []);

  const checkHealth = useCallback(async () => {
    try {
      const [, resumeStatus] = await Promise.all([
        api.listJobs(),
        api.getResumeStatus().catch(() => null)
      ]);
      setResumeInfo(resumeStatus);
      setGatewayStatus(resumeStatus?.loaded ? 'online' : 'warn');
    } catch {
      setGatewayStatus('offline');
    }
  }, []);

  useEffect(() => {
    checkHealth();
    const interval = setInterval(checkHealth, 30000);
    return () => clearInterval(interval);
  }, [checkHealth]);

  return (
    <div className="app-shell">
      <header className="topbar">
        <div className="topbar-inner">
          <div className="brand">
            <div className="brand-icon">
              <SearchCheck size={20} />
            </div>
            <div>
              <h1 className="brand-title">AI Job Hunter</h1>
              <p className="brand-subtitle">Live Regional Discovery · Resume Fit Gate &amp; Sponsorship Verification</p>
            </div>
          </div>

          <nav className="nav-tabs" aria-label="Workspace navigation">
            <span className="nav-tab active" style={{ cursor: 'default' }}>
              <Briefcase size={15} />
              Live Job Discovery
            </span>
            <button
              type="button"
              className="nav-tab"
              onClick={() => setShowResumeModal(true)}
              title="View active resume and detected matching skills"
            >
              <FileCheck2 size={15} />
              {resumeInfo?.loaded
                ? `Resume (${resumeInfo.skillCount || 0} skills)`
                : 'Resume Profile'}
            </button>
          </nav>

          <div className="status-wrap">
            <button
              type="button"
              className="status-pill"
              onClick={() => setShowStatusPopover((v) => !v)}
              title="Click to inspect service and resume matcher status"
            >
              <span className={`status-dot ${gatewayStatus}`} />
              {gatewayStatus === 'online'
                ? 'Ready'
                : gatewayStatus === 'warn'
                ? 'Check Resume File'
                : gatewayStatus === 'offline'
                ? 'Services Offline'
                : 'Checking...'}
            </button>

            {showStatusPopover && (
              <div className="status-popover">
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '10px' }}>
                  <strong style={{ fontSize: '13px', display: 'flex', alignItems: 'center', gap: '6px' }}>
                    <FileCheck2 size={14} color="#0d9488" /> Runtime Status
                  </strong>
                  <button type="button" className="btn btn-secondary btn-sm" onClick={checkHealth}>
                    <RefreshCw size={12} /> Refresh
                  </button>
                </div>

                <div style={{ display: 'flex', flexDirection: 'column', gap: '6px', fontSize: '12.5px' }}>
                  <div style={{ display: 'flex', justifyContent: 'space-between' }}>
                    <span>Job Scraper &amp; MySQL</span>
                    <span style={{ color: gatewayStatus === 'offline' ? '#e11d48' : '#059669', fontWeight: 600 }}>
                      {gatewayStatus === 'offline' ? 'Offline' : 'Connected'}
                    </span>
                  </div>
                  <div style={{ display: 'flex', justifyContent: 'space-between', gap: '8px' }}>
                    <span>Match Resume Source</span>
                    <span style={{ color: resumeInfo?.loaded ? '#059669' : '#e11d48', fontWeight: 600, display: 'inline-flex', alignItems: 'center', gap: '4px' }}>
                      {resumeInfo?.loaded ? (
                        <>
                          <CheckCircle2 size={12} /> Loaded
                        </>
                      ) : (
                        <>
                          <XCircle size={12} /> Missing
                        </>
                      )}
                    </span>
                  </div>
                  {resumeInfo?.fileName && (
                    <div style={{ fontSize: '11.5px', color: '#475569', marginTop: '4px', wordBreak: 'break-all' }}>
                      File: <code>{resumeInfo.fileName}</code> ({resumeInfo.skillCount || 0} skills)
                    </div>
                  )}
                  {resumeInfo?.error && (
                    <div style={{ fontSize: '11.5px', color: '#e11d48', marginTop: '4px' }}>
                      {resumeInfo.error}
                    </div>
                  )}
                </div>
              </div>
            )}
          </div>
        </div>
      </header>

      <main className="main-container">
        <JobsWorkspace
          notify={notify}
          resumeInfo={resumeInfo}
          onOpenResumeModal={() => setShowResumeModal(true)}
        />
      </main>

      {showResumeModal && (
        <div className="modal-backdrop" onClick={() => setShowResumeModal(false)}>
          <div className="modal-card" onClick={(e) => e.stopPropagation()} role="dialog" aria-modal="true" aria-label="Active Resume Match Profile">
            <div className="card-header">
              <h2 className="card-title">
                <FileCheck2 size={16} color="#0d9488" />
                Active Resume Match Profile
              </h2>
              <button type="button" className="btn btn-secondary btn-sm" onClick={() => setShowResumeModal(false)}>
                <X size={14} /> Close
              </button>
            </div>
            <div className="card-body" style={{ display: 'flex', flexDirection: 'column', gap: '14px' }}>
              <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '10px', background: '#f6fbfd', border: '1px solid #d8e6f0', borderRadius: '10px', padding: '12px 14px', fontSize: '12.5px' }}>
                <div>
                  <div style={{ color: '#64748b', fontWeight: 600 }}>Loaded File</div>
                  <div style={{ fontWeight: 600, color: '#0f172a' }}>{resumeInfo?.fileName || 'Not found'}</div>
                </div>
                <div>
                  <div style={{ color: '#64748b', fontWeight: 600 }}>Extracted Size</div>
                  <div style={{ fontWeight: 600, color: '#0f172a' }}>{resumeInfo?.charLength ? `${resumeInfo.charLength} chars` : '—'}</div>
                </div>
                <div style={{ gridColumn: 'span 2' }}>
                  <div style={{ color: '#64748b', fontWeight: 600, display: 'inline-flex', alignItems: 'center', gap: '4px' }}>
                    <FolderOpen size={12} /> Watch Directory
                  </div>
                  <div style={{ fontFamily: 'Consolas, monospace', fontSize: '12px', color: '#334155', marginTop: '2px' }}>
                    {resumeInfo?.directory || 'C:\\JAISON\'S FILES\\Resume_Updated'}
                  </div>
                </div>
              </div>

              <div>
                <div style={{ fontSize: '12.5px', fontWeight: 600, color: '#0f766e', marginBottom: '8px' }}>
                  Detected Technical Skills ({resumeInfo?.skillCount || 0})
                </div>
                {Array.isArray(resumeInfo?.detectedSkills) && resumeInfo.detectedSkills.length > 0 ? (
                  <div className="badges-row">
                    {resumeInfo.detectedSkills.map((skill) => (
                      <span key={skill} className="badge badge-emerald">
                        {skill}
                      </span>
                    ))}
                  </div>
                ) : (
                  <p style={{ margin: 0, fontSize: '13px', color: '#64748b' }}>
                    No skills detected yet. Place your latest .docx or .pdf resume in the watch directory and click Refresh.
                  </p>
                )}
              </div>

              <div style={{ fontSize: '12px', color: '#475569', background: '#f0fdfa', border: '1px solid #99f6e4', borderRadius: '8px', padding: '10px 12px' }}>
                <strong>Scoring Breakdown:</strong> 55% JD Technical Skill Overlap · 20% Searched Keywords · 15% Experience Alignment · 10% Architecture &amp; Delivery Practices (non-matching primary titles &amp; &lt;2 matched skills are capped below 45%).
              </div>
            </div>
          </div>
        </div>
      )}

      <div className="toast-stack" aria-live="polite">
        {toasts.map((toast) => (
          <div key={toast.id} className={`toast ${toast.type}`}>
            <span>{toast.message}</span>
          </div>
        ))}
      </div>
    </div>
  );
}
