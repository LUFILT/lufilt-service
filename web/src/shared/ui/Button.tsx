import { forwardRef, type ButtonHTMLAttributes } from 'react';

/** Visual roles only. Native button attributes and event handlers remain with the caller. */
export type ButtonVariant = 'secondary' | 'primary' | 'studio' | 'soft' | 'ghost' | 'danger';
export type ButtonSize = 'default' | 'small';

export interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
    variant?: ButtonVariant;
    size?: ButtonSize;
}

const variantClass: Record<ButtonVariant, string> = {
    secondary: '',
    primary: 'primary',
    studio: 'primary studio-action',
    soft: 'soft',
    ghost: 'ghost',
    danger: 'danger',
};

export const Button = forwardRef<HTMLButtonElement, ButtonProps>(function Button(
    { variant = 'secondary', size = 'default', className, ...nativeProps }, ref,
) {
    // Keep the browser's native form submit behavior; callers set type="button" when needed.
    const classes = ['btn', variantClass[variant], size === 'small' ? 'tiny' : '', className]
        .filter(Boolean).join(' ');
    return <button {...nativeProps} ref={ref} className={classes} />;
});
