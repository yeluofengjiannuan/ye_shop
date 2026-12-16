/** 与后端 AddressDTO / UserDetailDTO 的手机号规则保持一致。 */
export const PHONE_PATTERN = /^1[3-9]\d{9}$/

export const isPhone = (value) => PHONE_PATTERN.test(String(value || '').trim())
