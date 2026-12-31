import { ToastService } from './toast.service';

describe('ToastService', () => {
  it('adds and removes toast notifications', () => {
    const service = new ToastService();
    service.success('Thành công', 'Đã lưu dữ liệu');
    expect(service.toasts().length).toBe(1);
    expect(service.toasts()[0].title).toBe('Thành công');

    const id = service.toasts()[0].id;
    service.remove(id);
    expect(service.toasts().length).toBe(0);
  });
});
