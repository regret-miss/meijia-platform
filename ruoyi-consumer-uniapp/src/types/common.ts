/** 消费者端统一响应信封（ConsumerResponseAdvice 将 R 改写为 {code,message,requestId,data}；
 *  少数返回 ResponseEntity<R> 的公开接口仍是 {code,msg,data}）。 */
export interface Envelope<T = unknown> {
  code: number
  message?: string
  msg?: string
  requestId?: string
  data: T
}

export class ApiError extends Error {
  code: number
  errorCode?: string
  constructor(code: number, message: string, errorCode?: string) {
    super(message)
    this.code = code
    this.errorCode = errorCode
  }
}