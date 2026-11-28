import { forwardRef, type InputHTMLAttributes, type SelectHTMLAttributes, type TextareaHTMLAttributes } from 'react';

function controlClass(base: string, custom?: string) {
    return [base, custom].filter(Boolean).join(' ');
}

export const Input = forwardRef<HTMLInputElement, InputHTMLAttributes<HTMLInputElement>>(function Input({ className, ...props }, ref) {
    return <input {...props} ref={ref} className={controlClass('fwork', className)} />;
});

export const Textarea = forwardRef<HTMLTextAreaElement, TextareaHTMLAttributes<HTMLTextAreaElement>>(function Textarea({ className, ...props }, ref) {
    return <textarea {...props} ref={ref} className={controlClass('fwork', className)} />;
});

type SelectProps = SelectHTMLAttributes<HTMLSelectElement> & { appearance?: 'field' | 'compact' };
export const Select = forwardRef<HTMLSelectElement, SelectProps>(function Select({ appearance = 'field', className, ...props }, ref) {
    return <select {...props} ref={ref} className={controlClass(appearance === 'compact' ? 'select' : 'fwork', className)} />;
});
