import { http } from './client'

export const fileApi = {
  upload(file: File) {
    const form = new FormData()
    form.append('file', file)
    return http.post<{ url: string }>('/files', form)
  }
}
