import React from 'react';
import { CheckCircle2, AlertTriangle, Info, X } from 'lucide-react';

export interface ToastData {
  title: string;
  message: string;
  type: 'success' | 'warning' | 'info';
}

interface NotificationToastProps {
  toast: ToastData | null;
  onClose: () => void;
}

export const NotificationToast: React.FC<NotificationToastProps> = ({ toast, onClose }) => {
  if (!toast) return null;

  return (
    <div className="fixed bottom-6 right-6 z-50 max-w-sm w-full bg-slate-900 text-white rounded-xl shadow-xl p-4 border border-slate-800 flex items-start gap-3 animate-in slide-in-from-bottom-4 duration-200">
      <div className="mt-0.5 shrink-0">
        {toast.type === 'success' && <CheckCircle2 className="w-5 h-5 text-emerald-400" />}
        {toast.type === 'warning' && <AlertTriangle className="w-5 h-5 text-amber-400" />}
        {toast.type === 'info' && <Info className="w-5 h-5 text-blue-400" />}
      </div>

      <div className="flex flex-col flex-1 min-w-0">
        <span className="text-xs font-bold leading-tight">{toast.title}</span>
        <span className="text-[11px] text-slate-300 leading-normal mt-0.5">{toast.message}</span>
      </div>

      <button
        onClick={onClose}
        className="text-slate-400 hover:text-white p-0.5 rounded transition-colors"
      >
        <X className="w-4 h-4" />
      </button>
    </div>
  );
};
