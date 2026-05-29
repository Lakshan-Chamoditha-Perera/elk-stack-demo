package com.abc.demo.dto;

public class CustomerDto {

    private Long   id;
    private String name;
    private String email;
    private String role;
    private String accountNumber;
    private String cardNumber;
    private String expirationDate;

    public CustomerDto() {}

    public CustomerDto(Long id, String name, String email, String role,
                       String accountNumber, String cardNumber, String expirationDate) {
        this.id             = id;
        this.name           = name;
        this.email          = email;
        this.role           = role;
        this.accountNumber  = accountNumber;
        this.cardNumber     = cardNumber;
        this.expirationDate = expirationDate;
    }

    public Long   getId()             { return id; }
    public String getName()           { return name; }
    public String getEmail()          { return email; }
    public String getRole()           { return role; }
    public String getAccountNumber()  { return accountNumber; }
    public String getCardNumber()     { return cardNumber; }
    public String getExpirationDate() { return expirationDate; }

    public void setId(Long id)                       { this.id = id; }
    public void setName(String name)                 { this.name = name; }
    public void setEmail(String email)               { this.email = email; }
    public void setRole(String role)                 { this.role = role; }
    public void setAccountNumber(String accountNumber)   { this.accountNumber = accountNumber; }
    public void setCardNumber(String cardNumber)         { this.cardNumber = cardNumber; }
    public void setExpirationDate(String expirationDate) { this.expirationDate = expirationDate; }

    @Override
    public String toString() {
        return "CustomerDto{" +
            "id=" + id +
            ", name='" + name + '\'' +
            ", email='" + email + '\'' +
            ", role='" + role + '\'' +
            ", accountNumber='" + accountNumber + '\'' +
            ", cardNumber='" + cardNumber + '\'' +
            ", expirationDate='" + expirationDate + '\'' +
            '}';
    }
}
