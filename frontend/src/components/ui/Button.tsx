import { forwardRef, type ButtonHTMLAttributes } from 'react'
import { LoaderCircle } from 'lucide-react'

const variants = {
  primary: 'bg-violet text-surface hover:bg-violet-dark',
  secondary: 'border border-border-strong bg-surface text-text-primary hover:bg-surface-subtle',
  ghost: 'text-violet-dark hover:bg-lavender',
  destructive: 'bg-error-text text-surface hover:underline',
}
type Props = ButtonHTMLAttributes<HTMLButtonElement> & { variant?: keyof typeof variants; loading?: boolean }

export const Button = forwardRef<HTMLButtonElement, Props>(function Button(
  { variant = 'primary', loading, disabled, type = 'button', children, className = '', ...props },
  ref,
) {
  return <button ref={ref} {...props} type={type} disabled={disabled || loading} aria-busy={loading}
    className={['inline-flex min-h-11 items-center justify-center gap-2 rounded-r-sm px-4 font-medium disabled:opacity-60', variants[variant], className].join(' ')}>
    {loading && <LoaderCircle size={16} aria-hidden="true" className="motion-safe:animate-spin" />}{children}
  </button>
})
