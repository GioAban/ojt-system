package com.iodev.practicum.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/**
 * Batch 29: ang bahagi-bahaging address (street, barangay, city / municipality, province, ZIP) na may PSGC code.
 * Pareho ang mga column sa companies at sa students. Idinadagdag lang (lahat NULL-able).
 * Ang lumang column na "address" pa rin ang may hawak ng ipinapakitang teksto (AddressFormat); ginagamit lang ang mga
 * bahaging ito kapag tugma pa sila sa "address" (kung hindi, lumang teksto ang turing).
 * Ang city ay ang opisyal na pangalan sa PSGC (hal. "City of Urdaneta"); ang AddressFormat ang nagpapakita ng "Urdaneta City".
 */
@Embeddable
public class AddressParts {

    @Column(name = "addr_street", length = 150)
    private String street;

    @Column(name = "addr_barangay", length = 120)
    private String barangay;

    /** null kapag tinype ("My barangay isn't listed") */
    @Column(name = "addr_barangay_code", length = 10)
    private String barangayCode;

    @Column(name = "addr_city", length = 120)
    private String city;

    @Column(name = "addr_city_code", length = 10)
    private String cityCode;

    @Column(name = "addr_province", length = 120)
    private String province;

    @Column(name = "addr_province_code", length = 10)
    private String provinceCode;

    @Column(name = "addr_zip", length = 4)
    private String zip;

    public AddressParts() {}

    public AddressParts(String street, String barangay, String barangayCode, String city, String cityCode,
                        String province, String provinceCode, String zip) {
        this.street = street;
        this.barangay = barangay;
        this.barangayCode = barangayCode;
        this.city = city;
        this.cityCode = cityCode;
        this.province = province;
        this.provinceCode = provinceCode;
        this.zip = zip;
    }

    /** Walang laman (lahat null): hindi bahagi-bahaging address */
    public boolean isEmpty() {
        return city == null && cityCode == null && province == null && provinceCode == null && barangay == null
                && street == null && zip == null;
    }

    public String getStreet() { return street; }
    public String getBarangay() { return barangay; }
    public String getBarangayCode() { return barangayCode; }
    public String getCity() { return city; }
    public String getCityCode() { return cityCode; }
    public String getProvince() { return province; }
    public String getProvinceCode() { return provinceCode; }
    public String getZip() { return zip; }
}
