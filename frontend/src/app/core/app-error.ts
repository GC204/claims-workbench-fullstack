import { ProblemDetails } from '../api/models/problem-details';

export class AppError extends Error {
  constructor(
    readonly problem: ProblemDetails,
    readonly httpStatus: number,
  ) {
    super(problem.detail || problem.title);
    this.name = 'AppError';
  }
}
