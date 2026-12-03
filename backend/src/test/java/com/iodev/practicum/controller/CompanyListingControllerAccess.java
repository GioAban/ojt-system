package com.iodev.practicum.controller;

import com.iodev.practicum.service.CompanyListingService.Row;

import java.io.IOException;
import java.io.OutputStream;
import java.util.List;

/** Para sa mga test sa ibang package: ang CSV ng Company & department list */
public final class CompanyListingControllerAccess {
    private CompanyListingControllerAccess() {}

    public static void csv(List<Row> rows, List<String> keys, OutputStream out) throws IOException {
        CompanyListingController.writeCsv(rows, keys, out);
    }
}
