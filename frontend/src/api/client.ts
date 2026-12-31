export interface FieldError {
  field: string;
  message: string;
}

export interface ProblemDetail {
  type?: string;
  title?: string;
  status?: number;
  detail?: string;
  instance?: string;
  errors?: FieldError[];
}

export class ApiError extends Error {
  readonly status: number;
  readonly problem: ProblemDetail;

  constructor(status: number, problem: ProblemDetail) {
    super(problem.detail ?? problem.title ?? `Request failed (${status})`);
    this.name = 'ApiError';
    this.status = status;
    this.problem = problem;
  }
}

async function throwResponseError(response: Response): Promise<never> {
  let problem: ProblemDetail = { status: response.status, title: response.statusText };
  try {
    problem = (await response.json()) as ProblemDetail;
  } catch {
    // Leave fallback status/title when the body is not JSON.
  }
  throw new ApiError(response.status, problem);
}

async function parseResponse<T>(response: Response): Promise<T> {
  if (!response.ok) {
    return throwResponseError(response);
  }
  if (response.status === 204) {
    return undefined as T;
  }
  return (await response.json()) as T;
}

export async function getJson<T>(path: string, signal?: AbortSignal): Promise<T> {
  const response = await fetch(path, {
    method: 'GET',
    headers: { Accept: 'application/json' },
    signal,
  });
  return parseResponse<T>(response);
}

export async function getText(
  path: string,
  accept = 'text/plain',
  signal?: AbortSignal,
): Promise<string> {
  const response = await fetch(path, {
    method: 'GET',
    headers: { Accept: accept },
    signal,
  });
  if (!response.ok) {
    return throwResponseError(response);
  }
  return response.text();
}

export async function postJson<TRequest, TResponse>(
  path: string,
  body: TRequest,
  signal?: AbortSignal,
): Promise<TResponse> {
  const response = await fetch(path, {
    method: 'POST',
    headers: {
      Accept: 'application/json',
      'Content-Type': 'application/json',
    },
    body: JSON.stringify(body),
    signal,
  });
  return parseResponse<TResponse>(response);
}

export async function putJson<TRequest>(
  path: string,
  body: TRequest,
  signal?: AbortSignal,
): Promise<void> {
  const response = await fetch(path, {
    method: 'PUT',
    headers: {
      Accept: 'application/json',
      'Content-Type': 'application/json',
    },
    body: JSON.stringify(body),
    signal,
  });
  await parseResponse<void>(response);
}

export async function deleteJson(path: string, signal?: AbortSignal): Promise<void> {
  const response = await fetch(path, {
    method: 'DELETE',
    headers: { Accept: 'application/json' },
    signal,
  });
  await parseResponse<void>(response);
}
