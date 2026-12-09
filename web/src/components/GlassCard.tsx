import React from 'react';

export const GlassCard: React.FC<{
  children: React.ReactNode;
  onClick?: () => void;
  style?: React.CSSProperties;
  className?: string;
  padding?: string;
}> = ({ children, onClick, style, className = '', padding = '14px' }) => {
  return (
    <div
      onClick={onClick}
      role={onClick ? 'button' : undefined}
      tabIndex={onClick ? 0 : undefined}
      onKeyDown={
        onClick
          ? (e) => {
              if (e.key === 'Enter' || e.key === ' ') {
                e.preventDefault();
                onClick();
              }
            }
          : undefined
      }
      className={`glass-card ${onClick ? 'glass-card-clickable' : ''} ${className}`}
      style={{ padding, display: 'flex', flexDirection: 'column', ...style }}
    >
      {children}
    </div>
  );
};

export const GlassCardHeader: React.FC<{
  title: string;
  icon?: React.ReactNode;
  trailing?: React.ReactNode;
}> = ({ title, icon, trailing }) => (
  <div
    style={{
      display: 'flex',
      alignItems: 'center',
      justifyContent: 'space-between',
      width: '100%',
      gap: 8,
    }}
  >
    <div style={{ display: 'flex', alignItems: 'center', gap: 5, minWidth: 0, flex: 1 }}>
      {icon && (
        <span style={{ color: 'rgba(255,255,255,0.56)', display: 'inline-flex', alignItems: 'center', flexShrink: 0 }}>
          {icon}
        </span>
      )}
      <span
        style={{
          fontSize: 11.5,
          fontWeight: 600,
          letterSpacing: '0.6px',
          textTransform: 'uppercase',
          color: 'rgba(255,255,255,0.56)',
          whiteSpace: 'nowrap',
          overflow: 'hidden',
          textOverflow: 'ellipsis',
        }}
      >
        {title}
      </span>
    </div>
    {trailing && <div style={{ flexShrink: 0 }}>{trailing}</div>}
  </div>
);

export const GlassDivider: React.FC<{ style?: React.CSSProperties }> = ({ style }) => (
  <div className="glass-divider" style={style} />
);

export const StatusDot: React.FC<{ color: string; size?: number }> = ({ color, size = 7 }) => (
  <span
    style={{
      display: 'inline-block',
      width: size,
      height: size,
      borderRadius: '50%',
      backgroundColor: color,
      flexShrink: 0,
    }}
  />
);

export const SpectralIndicatorBar: React.FC<{
  fraction: number;
  colors: string[];
  height?: number;
}> = ({ fraction, colors, height = 10 }) => {
  const clamped = Math.max(0, Math.min(1, fraction));
  return (
    <div style={{ position: 'relative', width: '100%', height, display: 'flex', alignItems: 'center' }}>
      <div
        style={{
          width: '100%',
          height: 5,
          borderRadius: 999,
          background: `linear-gradient(90deg, ${colors.join(', ')})`,
        }}
      />
      <div
        style={{
          position: 'absolute',
          left: `calc(${clamped * 100}% - 4.5px)`,
          width: 9,
          height: 9,
          borderRadius: '50%',
          backgroundColor: '#FFFFFF',
          boxShadow: '0 0 0 2px rgba(10, 22, 45, 0.85)',
        }}
      />
    </div>
  );
};
