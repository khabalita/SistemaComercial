package com.khabalita.sistemacomercial.Service.Impl;

public class CashRegisterNotOpenException extends IllegalStateException {

    public CashRegisterNotOpenException(String message) {
        super(message);
    }
}
