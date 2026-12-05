# API Documentation

## 1. Swagger / OpenAPI (khi chạy Backend ở profile `dev`)
- **Swagger UI:** `http://localhost:8080/api/swagger-ui.html`
- **OpenAPI JSON:** `http://localhost:8080/api/v3/api-docs`

## 2. Postman Collection
Import file [Gym-Management.postman_collection.json](file:///c:/Users/Asus/OneDrive/Documents/da/Gym-Management/docs/api-documentation/Gym-Management.postman_collection.json) vào Postman.

### Biến Collection
| Biến | Giá trị mặc định | Ghi chú |
|---|---|---|
| `baseUrl` | `http://localhost:8080/api` | Prefix API |
| `accessToken` | *(tự gán sau khi chạy Login)* | Bearer JWT |
| `refreshToken` | *(tự gán sau khi chạy Login)* | Dùng cho `/auth/refresh` |
| `sepayApiKey` | *(khớp `SEPAY_WEBHOOK_API_KEY` trong `backend/.env`)* | Header `Authorization: Apikey {{sepayApiKey}}` |
| `paymentCode` | *(cập nhật từ kết quả `POST /payments/create-qr`)* | Nội dung chuyển khoản để test webhook |
