export function expectArrayResponse(response, description) {
  if (!Array.isArray(response)) {
    throw new Error(`WarmConnect returned an invalid ${description}.`)
  }
  return response
}
