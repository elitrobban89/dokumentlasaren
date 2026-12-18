package se.elitrobban.dokumentlasaren.web;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ControllerRulesTest {

    @Test
    void adminnyckelnMasteStamma() {
        assertTrue(AdminController.keyMatches("hemlig", "hemlig"));
        assertFalse(AdminController.keyMatches("hemlig", "Hemlig"));
        assertFalse(AdminController.keyMatches("hemlig", null));
    }

    @Test
    void utanAdminnyckelArUppladdningenAvstangd() {
        assertFalse(AdminController.keyMatches("", ""));
        assertFalse(AdminController.keyMatches(null, "något"));
    }

    @Test
    void besokaridKontrolleras() {
        assertTrue(SearchController.isValidVisitor("3f2a9c1e-7b4d-4e8a-9f00-123456789abc"));
        assertFalse(SearchController.isValidVisitor("kort"));
        assertFalse(SearchController.isValidVisitor("webb:cache:*"));
        assertFalse(SearchController.isValidVisitor(null));
    }
}
