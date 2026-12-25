package com.shopstockfinder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import com.google.gson.Gson;
import com.sun.net.httpserver.HttpServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import okhttp3.OkHttpClient;
import org.junit.Test;

public class StockClientTest
{
	private static volatile String userAgent;

	@Test
	public void onlyEncryptedOrLocalServersAreUsed()
	{
		assertEquals("https://stock.example/v1/stock", StockClient.endpoint(" https://stock.example ", "stock").toString());
		assertEquals("http://127.0.0.1:8787/v1/stock", StockClient.endpoint("http://127.0.0.1:8787", "stock").toString());
		assertNull(StockClient.endpoint("http://stock.example", "stock"));
		assertNull(StockClient.endpoint("http://127.0.0.1.evil.example", "stock"));
		assertNull(StockClient.endpoint("nonsense", "stock"));
	}

	@Test
	public void unusableSightingsAreDropped() throws Exception
	{
		List<StockClient.Sighting> found = ask("null,{\"item\":565,\"qty\":-1},");
		assertEquals(1, found.size());
		assertEquals(12, found.get(0).getQty());
		assertTrue(userAgent.contains("Shop-Stock-Finder"));
	}

	@Test
	public void hugeAnswersAreRefused() throws Exception
	{
		char[] padding = new char[5 * 1024 * 1024];
		Arrays.fill(padding, ' ');
		assertNull(ask(new String(padding)));
	}

	/** Null when the client reported an error. */
	private static List<StockClient.Sighting> ask(String padding) throws Exception
	{
		byte[] answer = ("{\"sightings\":[" + padding + "{\"item\":565,\"world\":512,\"name\":\"Shop\",\"qty\":12,\"ageSeconds\":3}]}")
			.getBytes(StandardCharsets.UTF_8);
		HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
		server.createContext("/", exchange ->
		{
			userAgent = exchange.getRequestHeaders().getFirst("User-Agent");
			exchange.sendResponseHeaders(200, answer.length);
			exchange.getResponseBody().write(answer);
			exchange.close();
		});
		server.start();
		try
		{
			CompletableFuture<List<StockClient.Sighting>> result = new CompletableFuture<>();
			new StockClient(new OkHttpClient(), new Gson()).find("http://127.0.0.1:" + server.getAddress().getPort(), List.of(565),
				AccountGroup.values()[0], result::complete, () -> result.complete(null));
			return result.get(20, TimeUnit.SECONDS);
		}
		finally
		{
			server.stop(0);
		}
	}
}
