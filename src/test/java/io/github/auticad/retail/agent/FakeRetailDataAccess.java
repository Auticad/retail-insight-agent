package io.github.auticad.retail.agent;

/** Permette ai test di altri pacchetti di usare i dati finti (FakeRetailData è visibile solo in questo pacchetto). */
public final class FakeRetailDataAccess {

    private FakeRetailDataAccess() {
    }

    public static RetailData create() {
        return new FakeRetailData();
    }
}
