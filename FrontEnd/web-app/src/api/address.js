/**
 * 收货地址（需要登录）
 * add/update -> JSON body AddressDTO { id?, receiver, phone, province, city, district, detailAddress, isDefault }
 * delete     -> query addressId
 */
import { get, post, put, del } from './request'

export const fetchAddresses = () => get('/api/address/list', { auth: true })

export const addAddress = (payload) => post('/api/address/add', { auth: true, body: payload })

export const updateAddress = (payload) => put('/api/address/update', { auth: true, body: payload })

export const removeAddress = (addressId) =>
  del('/api/address/delete', { auth: true, params: { addressId } })
