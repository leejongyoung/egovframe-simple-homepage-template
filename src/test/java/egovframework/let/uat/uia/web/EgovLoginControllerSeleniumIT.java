package egovframework.let.uat.uia.web;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebDriverException;
import org.openqa.selenium.chrome.ChromeDriver;

class EgovLoginControllerSeleniumIT {

	private WebDriver driver;

	@BeforeEach
	void setup() {
		try {
			driver = new ChromeDriver();
			driver.get("http://localhost:8080/egovframe-simple-homepage-template/uat/uia/egovLoginUsr.do");
		} catch (WebDriverException e) {
			Assumptions.abort("ChromeDriver 또는 테스트 서버를 사용할 수 없어 테스트를 건너뜁니다.");
		}
	}

	@AfterEach
	void tearDown() {
		if (driver != null) {
			driver.quit();
		}
	}

	@Test
	void loginAsAdmin() {
		driver.findElement(By.id("id")).sendKeys("admin");
		driver.findElement(By.id("password")).sendKeys("1");
		driver.findElement(By.cssSelector("form[name='loginForm'] a.btn")).click();

		driver.manage().timeouts().implicitlyWait(Duration.ofSeconds(5));
		String loginName = driver.findElement(By.cssSelector(".header .top_menu .t > span")).getText();
		assertEquals("관리자님", loginName, "로그인 실패");
	}
}