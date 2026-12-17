import { useState } from 'react';
import type { FormEvent, ReactNode } from 'react';

import type { RegisterRequest } from '@/api';
import { Button, PasswordInput } from '@/components/ui';

import { phoneProblem } from '@/lib/phone';

import { formatRut, isValidRut } from './rut';

export interface RegisterFormProps {
  /** Called with the data of the new account. */
  onSubmit: (account: RegisterRequest) => void;
  /** Whether a call is in flight. */
  submitting: boolean;
  /** Answer of the server to the last attempt, shown next to the button. */
  error?: ReactNode;
  /** The person typed: an answer about the old values is stale. */
  onEdit?: () => void;
}

type Field = 'email' | 'rut' | 'phone' | 'password';

interface Values {
  email: string;
  rut: string;
  phone: string;
  password: string;
}

/**
 * Every problem of the form at once, each with its field (QA de casos de
 * borde, X06). The server stays the authority: a used email is its answer.
 */
export function registerProblems(values: Values): Partial<Record<Field, string>> {
  const problems: Partial<Record<Field, string>> = {};
  const email = values.email.trim();

  if (email.length === 0) {
    problems.email = 'Escribe tu correo.';
  } else if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
    problems.email = 'Revisa el correo: debe ser como nombre@ejemplo.cl.';
  }

  if (values.rut.trim().length > 0 && !isValidRut(values.rut)) {
    problems.rut = 'Revisa el RUT: el dígito verificador no coincide.';
  }

  const phone = phoneProblem(values.phone);

  if (phone !== null) {
    problems.phone = phone;
  }

  const password = values.password;

  if (
    password.length < 10 ||
    !/[A-Z]/.test(password) ||
    !/[a-z]/.test(password) ||
    !/\d/.test(password)
  ) {
    problems.password = 'La contraseña necesita 10 caracteres o más, con mayúscula, minúscula y número.';
  }

  return problems;
}

/** Message under a field, and the attributes that tie it to the field. */
function FieldProblem({ id, message }: { id: string; message: string | undefined }) {
  return message === undefined ? null : (
    <p id={id} role="alert" className="text-xs font-semibold text-destructive">
      {message}
    </p>
  );
}

const INPUT_CLASSES =
  'h-11 w-full rounded-control border border-border bg-surface px-3 text-sm text-foreground placeholder:text-foreground-muted';

/**
 * Account creation of the unified portal.
 *
 * It calls the endpoint that really exists (`POST /auth/register`); the
 * account is created with the role `Cliente` and the roles are assigned by
 * the backend, never by the form.
 */
export function RegisterForm({ onSubmit, submitting, error, onEdit }: RegisterFormProps) {
  const [email, setEmail] = useState('');
  const [rut, setRut] = useState('');
  const [name, setName] = useState('');
  const [lastName, setLastName] = useState('');
  const [phone, setPhone] = useState('');
  const [password, setPassword] = useState('');
  const [tried, setTried] = useState(false);

  // After the first attempt the problems follow what is typed, so a fixed
  // field loses its message at once.
  const problems = tried ? registerProblems({ email, rut, phone, password }) : {};

  const fieldProps = (field: Field, id: string) => ({
    'aria-invalid': problems[field] !== undefined,
    'aria-describedby': problems[field] !== undefined ? `${id}-problem` : undefined,
    className: `${INPUT_CLASSES} ${problems[field] !== undefined ? 'border-destructive' : ''}`,
  });

  const edit =
    (set: (value: string) => void) =>
    (value: string): void => {
      set(value);
      onEdit?.();
    };

  const handleSubmit = (event: FormEvent<HTMLFormElement>): void => {
    event.preventDefault();
    setTried(true);

    if (Object.keys(registerProblems({ email, rut, phone, password })).length > 0) {
      return;
    }

    onSubmit({
      email: email.trim(),
      password,
      rut: rut.trim().length > 0 ? rut.trim() : null,
      name: name.trim().length > 0 ? name.trim() : null,
      lastName: lastName.trim().length > 0 ? lastName.trim() : null,
      phone: phone.trim().length > 0 ? phone.trim() : null,
    });
  };

  return (
    <form className="flex flex-col gap-4" onSubmit={handleSubmit} noValidate>
      <div className="flex flex-col gap-1.5">
        <label className="text-sm font-semibold text-foreground" htmlFor="register-email">
          Correo electrónico
        </label>
        <input
          id="register-email"
          name="email"
          type="email"
          autoComplete="email"
          placeholder="nombre@ejemplo.cl"
          value={email}
          onChange={(event) => edit(setEmail)(event.target.value)}
          {...fieldProps('email', 'register-email')}
        />
        <FieldProblem id="register-email-problem" message={problems.email} />
      </div>

      <div className="flex flex-col gap-1.5">
        <label className="text-sm font-semibold text-foreground" htmlFor="register-rut">
          RUT
        </label>
        <input
          id="register-rut"
          name="rut"
          autoComplete="off"
          placeholder="16.482.915-K"
          value={rut}
          onChange={(event) => edit(setRut)(formatRut(event.target.value))}
          {...fieldProps('rut', 'register-rut')}
        />
        <FieldProblem id="register-rut-problem" message={problems.rut} />
      </div>

      <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
        <div className="flex flex-col gap-1.5">
          <label className="text-sm font-semibold text-foreground" htmlFor="register-name">
            Nombre
          </label>
          <input
            id="register-name"
            name="name"
            autoComplete="given-name"
            value={name}
            onChange={(event) => edit(setName)(event.target.value)}
            className={INPUT_CLASSES}
          />
        </div>
        <div className="flex flex-col gap-1.5">
          <label className="text-sm font-semibold text-foreground" htmlFor="register-last-name">
            Apellido
          </label>
          <input
            id="register-last-name"
            name="lastName"
            autoComplete="family-name"
            value={lastName}
            onChange={(event) => edit(setLastName)(event.target.value)}
            className={INPUT_CLASSES}
          />
        </div>
      </div>

      <div className="flex flex-col gap-1.5">
        <label className="text-sm font-semibold text-foreground" htmlFor="register-phone">
          Teléfono
        </label>
        <input
          id="register-phone"
          name="phone"
          type="tel"
          autoComplete="tel"
          placeholder="+56911112222"
          value={phone}
          onChange={(event) => edit(setPhone)(event.target.value)}
          {...fieldProps('phone', 'register-phone')}
        />
        <FieldProblem id="register-phone-problem" message={problems.phone} />
      </div>

      <div className="flex flex-col gap-1.5">
        <label className="text-sm font-semibold text-foreground" htmlFor="register-password">
          Contraseña
        </label>
        <PasswordInput
          id="register-password"
          name="password"
          autoComplete="new-password"
          value={password}
          onChange={(event) => edit(setPassword)(event.target.value)}
          {...fieldProps('password', 'register-password')}
        />
        {problems.password !== undefined ? (
          <FieldProblem id="register-password-problem" message={problems.password} />
        ) : (
          <p className="text-xs text-foreground-secondary">
            Mínimo 10 caracteres, con mayúscula, minúscula y número.
          </p>
        )}
      </div>

      {error}

      <Button type="submit" disabled={submitting} className="w-full">
        {submitting ? 'Creando cuenta...' : 'Crear Cuenta en FlashDrop'}
      </Button>
    </form>
  );
}
