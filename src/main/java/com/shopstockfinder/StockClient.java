package com.shopstockfinder;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import javax.inject.Inject;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/** Talks to the stock server. Every call is asynchronous. */
@Slf4j
class StockClient
{
	private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");

	@Value
	static class Sighting
	{
		int item;
		int world;
		String name;
		int qty;
		int ageSeconds;
	}

	private static class StockResponse
	{
		private List<Sighting> sightings;
	}

	/** How long to stop sending reports after the server refuses one. */
	private static final long PAUSE_NANOS = TimeUnit.MINUTES.toNanos(1);

	/** Many times the largest real answer. Keeps a faulty server from filling the client's memory. */
	private static final long MAX_ANSWER_BYTES = 4 * 1024 * 1024;

	private static final String USER_AGENT = "Shop-Stock-Finder (https://github.com/JaxDaniel/shop-stock-finder)";

	private final OkHttpClient http;
	private final Gson gson;
	private volatile long refusedAt = System.nanoTime() - PAUSE_NANOS;

	@Inject
	StockClient(OkHttpClient http, Gson gson)
	{
		// the server never redirects, so following one could only lead somewhere unintended
		this.http = http.newBuilder().followRedirects(false).build();
		this.gson = gson;
	}

	void submit(String server, ShopReport report, String shopName, Runnable onSaved)
	{
		HttpUrl url = endpoint(server, "reports");
		if (url == null || System.nanoTime() - refusedAt < PAUSE_NANOS)
		{
			return;
		}
		List<int[]> items = new ArrayList<>();
		report.getStock().forEach((id, qty) -> items.add(new int[]{id, qty}));
		Map<String, Object> body = new HashMap<>();
		body.put("world", report.getWorld());
		body.put("group", report.getGroup().getKey());
		body.put("name", shopName);
		body.put("items", items);

		Request request = request(url).post(RequestBody.create(JSON, gson.toJson(body))).build();
		http.newCall(request).enqueue(new Callback()
		{
			@Override
			public void onFailure(Call call, IOException e)
			{
				log.debug("Could not send shop stock", e);
			}

			@Override
			public void onResponse(Call call, Response response)
			{
				try (Response r = response)
				{
					if (!r.isSuccessful())
					{
						log.debug("Stock server rejected a report: {}", r.code());
						if (r.code() == 429 || r.code() >= 500)
						{
							refusedAt = System.nanoTime();
						}
						return;
					}
				}
				onSaved.run();
			}
		});
	}

	/** Returns the call so it can be cancelled, or null when the server address is invalid. Callbacks run off the client thread. */
	@Nullable
	Call find(String server, Collection<Integer> itemIds, AccountGroup group, Consumer<List<Sighting>> onResult, Runnable onError)
	{
		HttpUrl url = endpoint(server, "stock");
		if (url == null)
		{
			onError.run();
			return null;
		}
		url = url.newBuilder()
			.addQueryParameter("item", itemIds.stream().map(String::valueOf).collect(Collectors.joining(",")))
			.addQueryParameter("group", group.getKey())
			.build();
		Call call = http.newCall(request(url).build());
		call.enqueue(new Callback()
		{
			@Override
			public void onFailure(Call call, IOException e)
			{
				if (!call.isCanceled())
				{
					log.debug("Could not look up shop stock", e);
					onError.run();
				}
			}

			@Override
			public void onResponse(Call call, Response response)
			{
				List<Sighting> sightings = null;
				try (Response r = response)
				{
					if (r.isSuccessful())
					{
						// a longer answer is cut off, and is then unreadable
						StockResponse parsed = gson.fromJson(r.peekBody(MAX_ANSWER_BYTES).string(), StockResponse.class);
						sightings = parsed == null || parsed.sightings == null ? null : parsed.sightings.stream()
							.filter(s -> s != null && s.qty >= 0 && s.ageSeconds >= 0).collect(Collectors.toList());
					}
				}
				catch (IOException | JsonParseException e)
				{
					log.debug("Unreadable answer from the stock server", e);
				}
				if (sightings == null)
				{
					onError.run();
				}
				else
				{
					onResult.accept(sightings);
				}
			}
		});
		return call;
	}

	private static Request.Builder request(HttpUrl url)
	{
		return new Request.Builder().url(url).header("User-Agent", USER_AGENT);
	}

	/** Null when the address is invalid or not encrypted. Only a server on this computer may go without encryption. */
	@Nullable
	static HttpUrl endpoint(String server, String name)
	{
		HttpUrl base = HttpUrl.parse(server.trim());
		boolean safe = base != null && (base.isHttps() || base.host().equals("127.0.0.1") || base.host().equals("localhost"));
		return !safe ? null : base.newBuilder().addPathSegments("v1/" + name).build();
	}
}
