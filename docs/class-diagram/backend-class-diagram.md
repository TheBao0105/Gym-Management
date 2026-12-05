# Backend Domain Class Diagram

```mermaid
classDiagram
    class User {
        +Long id
        +String email
        +String passwordHash
        +String fullName
        +Role role
        +UserStatus status
    }
    class Employee {
        +Long id
        +String employeeCode
        +String position
        +EmployeeShift shift
        +BigDecimal salary
        +EmployeeStatus status
    }
    class Member {
        +Long id
        +String memberCode
        +String checkinToken
        +LocalDate joinDate
        +MemberStatus status
    }
    class GymPackage {
        +Long id
        +String code
        +String name
        +BigDecimal price
        +Integer durationDays
        +PackageStatus status
    }
    class Membership {
        +Long id
        +String packageName
        +BigDecimal priceAtPurchase
        +LocalDate startDate
        +LocalDate endDate
        +MembershipStatus status
        +isValidOn(LocalDate) boolean
    }
    class Room {
        +Long id
        +String code
        +String name
        +Integer capacity
        +RoomStatus status
    }
    class Trainer {
        +Long id
        +String code
        +String fullName
        +TrainerStatus status
    }
    class Schedule {
        +Long id
        +String title
        +LocalDateTime startTime
        +LocalDateTime endTime
        +Integer capacity
        +Integer bookedCount
        +ScheduleStatus status
    }
    class Booking {
        +Long id
        +String bookingCode
        +BookingStatus status
    }
    class Payment {
        +Long id
        +String paymentCode
        +BigDecimal amount
        +PaymentMethod method
        +PaymentStatus status
        +String providerTransactionId
    }
    class CheckIn {
        +Long id
        +LocalDateTime checkInTime
        +LocalDateTime checkOutTime
        +CheckInMethod method
        +CheckInStatus status
    }

    User "1" -- "0..1" Employee
    User "1" -- "0..1" Member
    Member "1" -- "0..*" Membership
    GymPackage "1" -- "0..*" Membership
    Room "1" -- "0..*" Schedule
    Trainer "0..1" -- "0..*" Schedule
    Member "1" -- "0..*" Booking
    Schedule "1" -- "0..*" Booking
    Membership "1" -- "0..*" Payment
    Member "1" -- "0..*" CheckIn
```
